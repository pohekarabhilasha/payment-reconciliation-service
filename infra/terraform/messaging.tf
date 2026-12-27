# Alerts for flagged payments: the reconciliation service publishes to SNS,
# and SNS delivers each alert to an SQS queue where it waits to be read.

resource "aws_sns_topic" "payment_alerts" {
  name              = "${var.project}-payment-alerts"
  kms_master_key_id = "alias/aws/sns"
}

resource "aws_sqs_queue" "payment_alerts" {
  name                      = "${var.project}-payment-alerts"
  message_retention_seconds = 1209600 # 14 days
  sqs_managed_sse_enabled   = true
}

resource "aws_sns_topic_subscription" "alerts_to_queue" {
  topic_arn = aws_sns_topic.payment_alerts.arn
  protocol  = "sqs"
  endpoint  = aws_sqs_queue.payment_alerts.arn
}

# Lets this SNS topic, and nothing else, put messages on the queue
resource "aws_sqs_queue_policy" "payment_alerts" {
  queue_url = aws_sqs_queue.payment_alerts.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "sns.amazonaws.com" }
      Action    = "sqs:SendMessage"
      Resource  = aws_sqs_queue.payment_alerts.arn
      Condition = { ArnEquals = { "aws:SourceArn" = aws_sns_topic.payment_alerts.arn } }
    }]
  })
}
