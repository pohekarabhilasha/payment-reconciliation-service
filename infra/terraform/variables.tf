variable "region" {
  description = "AWS region. eu-west-1 is Ireland."
  type        = string
  default     = "eu-west-1"
}

variable "project" {
  description = "Name used in front of every resource"
  type        = string
  default     = "payments"
}

variable "github_repo" {
  description = "GitHub repo allowed to deploy, as owner/name"
  type        = string
  default     = "pohekarabhilasha/payment-reconciliation-service"
}

variable "db_username" {
  description = "PostgreSQL user for the reconciliation service"
  type        = string
  default     = "reconciliation"
}

variable "image_tag" {
  description = "Docker image tag that ECS runs"
  type        = string
  default     = "latest"
}
