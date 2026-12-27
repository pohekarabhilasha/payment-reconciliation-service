# One public entry point. /api/payments goes to the ingestion service,
# everything else goes to the reconciliation service.
# HTTP only for this demo. A real system would add HTTPS with a certificate.

resource "aws_lb" "main" {
  name               = "${var.project}-alb"
  load_balancer_type = "application"
  subnets            = aws_subnet.public[*].id
  security_groups    = [aws_security_group.alb.id]
}

resource "aws_lb_target_group" "reconciliation" {
  name        = "${var.project}-reconciliation"
  port        = 8080
  protocol    = "HTTP"
  target_type = "ip"
  vpc_id      = aws_vpc.main.id

  health_check {
    path    = "/actuator/health"
    matcher = "200"
  }
}

resource "aws_lb_target_group" "ingestion" {
  name        = "${var.project}-ingestion"
  port        = 8081
  protocol    = "HTTP"
  target_type = "ip"
  vpc_id      = aws_vpc.main.id

  health_check {
    path    = "/actuator/health"
    matcher = "200"
  }
}

resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.main.arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.reconciliation.arn
  }
}

resource "aws_lb_listener_rule" "payments_to_ingestion" {
  listener_arn = aws_lb_listener.http.arn
  priority     = 10

  condition {
    path_pattern {
      values = ["/api/payments", "/api/payments/*"]
    }
  }

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.ingestion.arn
  }
}
