resource "aws_ecs_cluster" "main" {
  name = var.project
}

# Kafka gets a private name, kafka.payments.local, that the apps use to find it
resource "aws_service_discovery_private_dns_namespace" "main" {
  name = "${var.project}.local"
  vpc  = aws_vpc.main.id
}

resource "aws_service_discovery_service" "kafka" {
  name = "kafka"

  dns_config {
    namespace_id = aws_service_discovery_private_dns_namespace.main.id
    dns_records {
      type = "A"
      ttl  = 10
    }
  }
}

locals {
  kafka_bootstrap = "kafka.${aws_service_discovery_private_dns_namespace.main.name}:9092"
}

# ---------- Kafka ----------
# One broker in a container. Cheaper than Amazon MSK, and fine for a demo.
# Its data is lost if the task restarts, which a real system would not accept.
resource "aws_ecs_task_definition" "kafka" {
  family                   = "${var.project}-kafka"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = 512
  memory                   = 1024
  execution_role_arn       = aws_iam_role.task_execution.arn

  container_definitions = jsonencode([{
    name         = "kafka"
    image        = "apache/kafka:4.0.0"
    essential    = true
    portMappings = [{ containerPort = 9092 }]
    environment = [
      { name = "KAFKA_NODE_ID", value = "1" },
      { name = "KAFKA_PROCESS_ROLES", value = "broker,controller" },
      { name = "KAFKA_CONTROLLER_QUORUM_VOTERS", value = "1@localhost:9093" },
      { name = "KAFKA_CONTROLLER_LISTENER_NAMES", value = "CONTROLLER" },
      { name = "KAFKA_LISTENERS", value = "PLAINTEXT://:9092,CONTROLLER://:9093" },
      { name = "KAFKA_ADVERTISED_LISTENERS", value = "PLAINTEXT://${local.kafka_bootstrap}" },
      { name = "KAFKA_LISTENER_SECURITY_PROTOCOL_MAP", value = "PLAINTEXT:PLAINTEXT,CONTROLLER:PLAINTEXT" },
      { name = "KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR", value = "1" },
      { name = "KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR", value = "1" },
      { name = "KAFKA_TRANSACTION_STATE_LOG_MIN_ISR", value = "1" },
      { name = "KAFKA_NUM_PARTITIONS", value = "3" },
      { name = "KAFKA_HEAP_OPTS", value = "-Xmx512m -Xms512m" },
      { name = "CLUSTER_ID", value = "MkU3OEVBNTcwNTJENDM2Qk" }
    ]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.kafka.name
        awslogs-region        = var.region
        awslogs-stream-prefix = "kafka"
      }
    }
  }])
}

resource "aws_ecs_service" "kafka" {
  name            = "kafka"
  cluster         = aws_ecs_cluster.main.id
  task_definition = aws_ecs_task_definition.kafka.arn
  desired_count   = 1
  launch_type     = "FARGATE"

  network_configuration {
    subnets          = aws_subnet.public[*].id
    security_groups  = [aws_security_group.kafka.id]
    assign_public_ip = true
  }

  service_registries {
    registry_arn = aws_service_discovery_service.kafka.arn
  }
}

# ---------- Reconciliation service (App 2) ----------
resource "aws_ecs_task_definition" "reconciliation" {
  family                   = "${var.project}-reconciliation"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = 512
  memory                   = 1024
  execution_role_arn       = aws_iam_role.task_execution.arn
  task_role_arn            = aws_iam_role.reconciliation_task.arn

  container_definitions = jsonencode([{
    name         = "reconciliation"
    image        = "${aws_ecr_repository.reconciliation.repository_url}:${var.image_tag}"
    essential    = true
    portMappings = [{ containerPort = 8080 }]
    environment = [
      { name = "PORT", value = "8080" },
      { name = "SPRING_DATASOURCE_URL", value = "jdbc:postgresql://${aws_db_instance.postgres.endpoint}/reconciliation" },
      { name = "SPRING_DATASOURCE_USERNAME", value = var.db_username },
      { name = "APP_KAFKA_ENABLED", value = "true" },
      { name = "KAFKA_BOOTSTRAP_SERVERS", value = local.kafka_bootstrap },
      { name = "APP_ALERTS_SNS_TOPIC_ARN", value = aws_sns_topic.payment_alerts.arn },
      { name = "AWS_REGION", value = var.region },
      { name = "SPRING_JPA_SHOW_SQL", value = "false" }
    ]
    secrets = [
      { name = "SPRING_DATASOURCE_PASSWORD", valueFrom = aws_ssm_parameter.db_password.arn },
      { name = "JWT_SECRET", valueFrom = aws_ssm_parameter.jwt_secret.arn }
    ]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.reconciliation.name
        awslogs-region        = var.region
        awslogs-stream-prefix = "app"
      }
    }
  }])
}

resource "aws_ecs_service" "reconciliation" {
  name                              = "reconciliation-service"
  cluster                           = aws_ecs_cluster.main.id
  task_definition                   = aws_ecs_task_definition.reconciliation.arn
  desired_count                     = 1
  launch_type                       = "FARGATE"
  health_check_grace_period_seconds = 180

  network_configuration {
    subnets          = aws_subnet.public[*].id
    security_groups  = [aws_security_group.apps.id]
    assign_public_ip = true
  }

  load_balancer {
    target_group_arn = aws_lb_target_group.reconciliation.arn
    container_name   = "reconciliation"
    container_port   = 8080
  }

  depends_on = [aws_lb_listener.http]
}

# ---------- Ingestion service (App 1) ----------
resource "aws_ecs_task_definition" "ingestion" {
  family                   = "${var.project}-ingestion"
  requires_compatibilities = ["FARGATE"]
  network_mode             = "awsvpc"
  cpu                      = 512
  memory                   = 1024
  execution_role_arn       = aws_iam_role.task_execution.arn
  task_role_arn            = aws_iam_role.ingestion_task.arn

  container_definitions = jsonencode([{
    name         = "ingestion"
    image        = "${aws_ecr_repository.ingestion.repository_url}:${var.image_tag}"
    essential    = true
    portMappings = [{ containerPort = 8081 }]
    environment = [
      { name = "PORT", value = "8081" },
      # Empty endpoint means "use real DynamoDB" with the task role's permissions
      { name = "APP_DYNAMODB_ENDPOINT", value = "" },
      { name = "APP_DYNAMODB_TABLE", value = aws_dynamodb_table.payments.name },
      { name = "APP_DYNAMODB_CREATE_TABLE", value = "false" },
      { name = "AWS_REGION", value = var.region },
      { name = "KAFKA_BOOTSTRAP_SERVERS", value = local.kafka_bootstrap }
    ]
    secrets = [
      { name = "JWT_SECRET", valueFrom = aws_ssm_parameter.jwt_secret.arn }
    ]
    logConfiguration = {
      logDriver = "awslogs"
      options = {
        awslogs-group         = aws_cloudwatch_log_group.ingestion.name
        awslogs-region        = var.region
        awslogs-stream-prefix = "app"
      }
    }
  }])
}

resource "aws_ecs_service" "ingestion" {
  name                              = "ingestion-service"
  cluster                           = aws_ecs_cluster.main.id
  task_definition                   = aws_ecs_task_definition.ingestion.arn
  desired_count                     = 1
  launch_type                       = "FARGATE"
  health_check_grace_period_seconds = 180

  network_configuration {
    subnets          = aws_subnet.public[*].id
    security_groups  = [aws_security_group.apps.id]
    assign_public_ip = true
  }

  load_balancer {
    target_group_arn = aws_lb_target_group.ingestion.arn
    container_name   = "ingestion"
    container_port   = 8081
  }

  depends_on = [aws_lb_listener.http]
}
