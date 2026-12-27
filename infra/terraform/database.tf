# RDS PostgreSQL for the reconciliation service
resource "aws_db_subnet_group" "main" {
  name       = "${var.project}-db"
  subnet_ids = aws_subnet.public[*].id
}

resource "aws_db_instance" "postgres" {
  identifier        = "${var.project}-postgres"
  engine            = "postgres"
  engine_version    = "16"
  instance_class    = "db.t4g.micro"
  allocated_storage = 20
  storage_type      = "gp3"
  storage_encrypted = true # encrypted at rest

  db_name  = "reconciliation"
  username = var.db_username
  password = random_password.db.result

  db_subnet_group_name   = aws_db_subnet_group.main.name
  vpc_security_group_ids = [aws_security_group.db.id]
  publicly_accessible    = false

  # Demo settings: easy to delete. A real system keeps backups and deletion protection on.
  backup_retention_period = 1
  skip_final_snapshot     = true
  deletion_protection     = false
}

# DynamoDB table for the ingestion service, keyed by the client's Idempotency-Key
resource "aws_dynamodb_table" "payments" {
  name         = "${var.project}-ingestion"
  billing_mode = "PAY_PER_REQUEST" # pay per request, nothing while idle
  hash_key     = "idempotencyKey"

  attribute {
    name = "idempotencyKey"
    type = "S"
  }

  server_side_encryption {
    enabled = true
  }

  point_in_time_recovery {
    enabled = true
  }
}
