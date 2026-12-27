# Private Docker image stores for the two services
resource "aws_ecr_repository" "reconciliation" {
  name         = "${var.project}/reconciliation-service"
  force_delete = true # lets "terraform destroy" remove it even with images inside

  image_scanning_configuration {
    scan_on_push = true
  }
}

resource "aws_ecr_repository" "ingestion" {
  name         = "${var.project}/ingestion-service"
  force_delete = true

  image_scanning_configuration {
    scan_on_push = true
  }
}
