# Each container's logs go to CloudWatch Logs, kept for 7 days
resource "aws_cloudwatch_log_group" "reconciliation" {
  name              = "/ecs/${var.project}/reconciliation-service"
  retention_in_days = 7
}

resource "aws_cloudwatch_log_group" "ingestion" {
  name              = "/ecs/${var.project}/ingestion-service"
  retention_in_days = 7
}

resource "aws_cloudwatch_log_group" "kafka" {
  name              = "/ecs/${var.project}/kafka"
  retention_in_days = 7
}

# Goes into ALARM as soon as a flagged-payment alert is waiting in the queue
resource "aws_cloudwatch_metric_alarm" "flagged_payments" {
  alarm_name          = "${var.project}-flagged-payments-waiting"
  alarm_description   = "A flagged payment alert is waiting for review"
  namespace           = "AWS/SQS"
  metric_name         = "ApproximateNumberOfMessagesVisible"
  dimensions          = { QueueName = aws_sqs_queue.payment_alerts.name }
  statistic           = "Maximum"
  period              = 60
  evaluation_periods  = 1
  threshold           = 0
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
}

# Goes into ALARM if the load balancer returns server errors
resource "aws_cloudwatch_metric_alarm" "server_errors" {
  alarm_name          = "${var.project}-server-errors"
  alarm_description   = "The services are returning 5xx errors"
  namespace           = "AWS/ApplicationELB"
  metric_name         = "HTTPCode_Target_5XX_Count"
  dimensions          = { LoadBalancer = aws_lb.main.arn_suffix }
  statistic           = "Sum"
  period              = 60
  evaluation_periods  = 1
  threshold           = 5
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
}
