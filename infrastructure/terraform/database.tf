# PostgreSQL 17 on RDS (D-052), private subnets only, encrypted, daily backups.
# The master password is generated and stored by RDS in Secrets Manager (manage_master_user_password):
# it never appears in Terraform code, variables or state.

resource "aws_db_subnet_group" "main" {
  name       = local.name
  subnet_ids = aws_subnet.private[*].id
}

resource "aws_db_parameter_group" "postgres" {
  name   = "${local.name}-pg17"
  family = "postgres17"

  # connections must use TLS
  parameter {
    name  = "rds.force_ssl"
    value = "1"
  }

  # log statements slower than 1 s: the first place to look when a report gets slow (D-043)
  parameter {
    name  = "log_min_duration_statement"
    value = "1000"
  }
}

resource "aws_db_instance" "main" {
  identifier     = local.name
  engine         = "postgres"
  engine_version = "17"
  instance_class = var.db_instance_class

  db_name                     = "opspilot"
  username                    = "opspilot"
  manage_master_user_password = true

  allocated_storage     = var.db_allocated_storage_gb
  max_allocated_storage = var.db_allocated_storage_gb * 5
  storage_type          = "gp3"
  storage_encrypted     = true

  db_subnet_group_name   = aws_db_subnet_group.main.name
  vpc_security_group_ids = [aws_security_group.db.id]
  parameter_group_name   = aws_db_parameter_group.postgres.name
  publicly_accessible    = false
  multi_az               = var.db_multi_az

  backup_retention_period    = 7
  backup_window              = "20:00-21:00" # UTC = 01:30-02:30 IST
  maintenance_window         = "sun:21:30-sun:22:30"
  auto_minor_version_upgrade = true

  deletion_protection       = var.deletion_protection
  skip_final_snapshot       = false
  final_snapshot_identifier = "${local.name}-final"
  copy_tags_to_snapshot     = true

  performance_insights_enabled = true
}
