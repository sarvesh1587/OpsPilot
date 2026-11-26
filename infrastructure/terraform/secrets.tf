# The JWT signing key. Terraform creates only the empty "box"; the value is put in by hand once
# (see RUNBOOK.md), so it is never in Terraform code or state. Rotating it = put a new value + restart tasks
# (everyone has to log in again, because old access/refresh tokens no longer verify).
resource "aws_secretsmanager_secret" "jwt" {
  name                    = "${local.name}/jwt-secret"
  description             = "OpsPilot JWT_SECRET (at least 32 characters)"
  recovery_window_in_days = 7
}
