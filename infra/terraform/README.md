# AWS infrastructure (Terraform)

Creates everything the two services need on AWS, in `eu-west-1` (Ireland).

| Part | What it does |
|---|---|
| VPC, 2 public subnets | The network. No NAT gateway, to keep the cost down |
| Security groups | Internet -> load balancer -> apps -> Kafka and PostgreSQL. Nothing else gets in |
| Application Load Balancer | One public address. `/api/payments` goes to the ingestion service, everything else to the reconciliation service |
| ECS Fargate | Runs 3 containers: reconciliation service, ingestion service, and Kafka |
| ECR | Private image stores for the two services |
| RDS PostgreSQL | Database for the reconciliation service, encrypted at rest |
| DynamoDB | `payments-ingestion` table for the ingestion service, encrypted, pay per request |
| SNS and SQS | Flagged-payment alerts: published to SNS, delivered to an SQS queue |
| SSM Parameter Store | Database password and JWT secret, as encrypted SecureStrings |
| IAM | One role per job, each allowed only what it needs. GitHub signs in with OIDC, no stored keys |
| CloudWatch | Logs for each container, plus alarms for flagged payments and server errors |

## Cost

It costs money only while it is running, roughly USD 0.15 to 0.25 an hour (load balancer, 3 Fargate tasks,
a small RDS instance and public IP addresses). Create it, test it, then delete it the same day:

```
terraform destroy
```

## Deploy, in order

1. `terraform init` then `terraform apply` (about 10 minutes, mostly RDS).
2. Copy the `github_deploy_role_arn` output into GitHub as the repository secret `AWS_DEPLOY_ROLE_ARN`.
3. In GitHub, run the **Deploy to AWS** workflow. It builds both images, pushes them to ECR and restarts the services.
4. Open `base_url`/actuator/health once the services are healthy.
5. `terraform destroy` when finished.
