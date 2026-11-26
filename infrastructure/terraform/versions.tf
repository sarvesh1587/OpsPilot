terraform {
  required_version = ">= 1.6"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.80"
    }
  }

  # State is local by default (fine for one person learning). For a team, keep state in S3 with locking:
  # create the bucket once by hand, then uncomment and run "terraform init -migrate-state". See RUNBOOK.md.
  # backend "s3" {
  #   bucket       = "<your-state-bucket>"
  #   key          = "opspilot/dev/terraform.tfstate"
  #   region       = "ap-south-1"
  #   encrypt      = true
  #   use_lockfile = true
  # }
}

provider "aws" {
  region = var.region

  # every resource gets these tags: easy to find everything OpsPilot costs in the billing console
  default_tags {
    tags = {
      Project     = "opspilot"
      Environment = var.environment
      ManagedBy   = "terraform"
    }
  }
}
