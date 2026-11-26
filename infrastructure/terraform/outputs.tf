output "api_url" {
  description = "Public address of the backend API."
  value       = "${var.certificate_arn == null ? "http" : "https"}://${aws_lb.main.dns_name}"
}

output "ecr_repository_url" {
  description = "Push the backend image here (docker tag/push), then set image_tag."
  value       = aws_ecr_repository.backend.repository_url
}

output "jwt_secret_name" {
  description = "Put the JWT secret value into this Secrets Manager secret once (see RUNBOOK.md)."
  value       = aws_secretsmanager_secret.jwt.name
}

output "log_group" {
  description = "CloudWatch log group of the backend."
  value       = aws_cloudwatch_log_group.backend.name
}

output "db_endpoint" {
  description = "Database host (private; reachable only from the backend tasks)."
  value       = aws_db_instance.main.address
}
