output "base_url" {
  description = "Public address of the load balancer"
  value       = "http://${aws_lb.main.dns_name}"
}

output "payments_api" {
  description = "POST payments here (ingestion service)"
  value       = "http://${aws_lb.main.dns_name}/api/payments"
}

output "github_deploy_role_arn" {
  description = "Save this as the AWS_DEPLOY_ROLE_ARN secret in GitHub"
  value       = aws_iam_role.github_deploy.arn
}

output "alerts_queue_url" {
  description = "SQS queue that receives flagged-payment alerts"
  value       = aws_sqs_queue.payment_alerts.url
}

output "ecr_reconciliation" {
  value = aws_ecr_repository.reconciliation.repository_url
}

output "ecr_ingestion" {
  value = aws_ecr_repository.ingestion.repository_url
}
