# Secrets live in SSM Parameter Store as encrypted SecureStrings, never in the code or the image.
# ECS reads them when a task starts and passes them in as environment variables.
# Note: Terraform keeps generated values in its state file, so the state must be kept private.

resource "random_password" "db" {
  length  = 32
  special = false
}

resource "random_password" "jwt" {
  length  = 64
  special = false
}

resource "aws_ssm_parameter" "db_password" {
  name  = "/${var.project}/db-password"
  type  = "SecureString"
  value = random_password.db.result
}

resource "aws_ssm_parameter" "jwt_secret" {
  name  = "/${var.project}/jwt-secret"
  type  = "SecureString"
  value = random_password.jwt.result
}
