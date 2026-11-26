variable "region" {
  description = "AWS region. ap-south-1 = Mumbai."
  type        = string
  default     = "ap-south-1"
}

variable "environment" {
  description = "Short environment name used in resource names (dev, staging, prod)."
  type        = string
  default     = "dev"

  validation {
    condition     = can(regex("^[a-z][a-z0-9-]{1,15}$", var.environment))
    error_message = "Use 2-16 lower-case letters, digits or dashes."
  }
}

variable "vpc_cidr" {
  description = "Address range of the VPC; two public and two private /24 subnets are cut from it."
  type        = string
  default     = "10.20.0.0/16"
}

variable "image_tag" {
  description = "Tag of the backend image in ECR to run (for example the git commit sha). Tags are immutable."
  type        = string
}

variable "desired_count" {
  description = "Number of backend tasks. 0 stops the service (no Fargate cost) while keeping everything else."
  type        = number
  default     = 1
}

variable "task_cpu" {
  description = "Fargate CPU units (256 = 0.25 vCPU)."
  type        = number
  default     = 512
}

variable "task_memory" {
  description = "Fargate memory in MiB. The JVM uses 75% of it as heap (MaxRAMPercentage in the Dockerfile)."
  type        = number
  default     = 1024
}

variable "db_instance_class" {
  description = "RDS instance size."
  type        = string
  default     = "db.t4g.micro"
}

variable "db_allocated_storage_gb" {
  description = "RDS storage in GB (gp3)."
  type        = number
  default     = 20
}

variable "db_multi_az" {
  description = "Standby copy in a second availability zone (roughly doubles the database cost). true for prod."
  type        = bool
  default     = false
}

variable "deletion_protection" {
  description = "Protects the database and load balancer from 'terraform destroy'. Set false only to tear down a test environment."
  type        = bool
  default     = true
}

variable "certificate_arn" {
  description = "ACM certificate for HTTPS on the load balancer. null = HTTP only (acceptable only for a short test)."
  type        = string
  default     = null
}

variable "app_url" {
  description = "Public address of the frontend, used in email links (OPSPILOT_APP_URL)."
  type        = string
  default     = "http://localhost:5173"
}

variable "log_retention_days" {
  description = "How long CloudWatch keeps backend logs."
  type        = number
  default     = 30
}
