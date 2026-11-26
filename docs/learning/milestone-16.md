# Milestone 16 walkthrough: AWS with Terraform (code, not yet applied)

**Pehle ek honest line:** yeh code kisi AWS account pe chala nahi hai. Real `apply` paise kharch karta hai, isliye woh
tumhari permission ke baad. Yahan sab kuch offline check hua: `terraform validate` + `terraform test` (mocked AWS).

```
internet ─80/443─> ALB ─8080─> ECS Fargate task ─5432/TLS─> RDS PostgreSQL (private)
                              (sirf ALB se inbound)
```

---

## 1. Terraform in 5 lines

```hcl
resource "aws_db_instance" "main" { ... }        # "yeh cheez honi chahiye"
aws_db_instance.main.address                     # doosre resource ka output use karo → Terraform order khud samajhta hai
variable "image_tag" {}                          # input
output "api_url" {}                              # result
```
`plan` = "kya badlega" dikhata hai, `apply` = karta hai, **state file** = Terraform ki yaad ki kya bana hua hai. State
mein resource attributes hote hain, isliye **password kabhi Terraform se set mat karo** (woh state mein plain text chala
jaata). Humne kya kiya:
- DB password: `manage_master_user_password = true` → RDS khud banata hai, Secrets Manager mein rakhta hai.
- JWT key: Terraform sirf khaali secret banata hai; value tum CLI se daalte ho.
- ECS container start hote waqt secret padhta hai: `secrets = [{ name = "JWT_SECRET", valueFrom = <arn> }]`.

---

## 2. Network: security groups = "kaun kisse baat kar sakta hai"

| From | To | Port |
|------|----|------|
| internet | ALB | 80, 443 |
| ALB SG | app SG | 8080 |
| app SG | db SG | 5432 |

Rules IP range se nahi, **security group reference** se: "jo bhi ALB group mein hai". ALB ke IPs badalte rehte hain,
rule nahi badalna padta. 8081 (metrics) kisi ke liye open nahi.

**NAT gateway kyun nahi?** Normal design: tasks private subnet mein, bahar jaane ke liye NAT. Par NAT ka ghante ka bill
dev setup mein sabse bada ho sakta hai. Trade-off (D-051): tasks public subnet mein public IP ke saath, lekin SG sirf
ALB se inbound allow karta hai. Database hamesha private.

---

## 3. Deploy bina downtime

```
deployment_minimum_healthy_percent = 100   # purana task tab tak chalega jab tak naya healthy na ho
deployment_circuit_breaker { rollback = true }   # naya kabhi healthy nahi hua → automatic wapas
```
ALB `/readyz` check karta hai (Milestone 15). **Migration rule:** naya code start hote waqt purana code abhi bhi chal
raha hota hai. Isliye column pehle add karo, use karo, aur hatao agle release mein ("expand / contract").

---

## 4. Infrastructure ke tests

```hcl
mock_provider "aws" { ... }       # koi AWS call nahi
run "database_is_private..." {
  assert { condition = aws_db_instance.main.publicly_accessible == false ... }
}
```
5 tests: DB private + encrypted + no password; tasks sirf 8080 ALB se; secrets sirf references; HTTPS redirect;
environment name validation. Check kiya ki ingress port 8081 karne par test **fail** hota hai (warna test kuch prove
nahi karta). Limit: mock ko AWS ke rules nahi pata (galat instance class pakdega nahi). Woh sirf real `plan` batata hai.

---

## Practice tasks
1. `RUNBOOK.md` padh ke likho: `terraform destroy` ke baad bhi kaunsi cheez paise le sakti hai? (hint: snapshot)
2. Ek test add karo: RDS `backup_retention_period >= 7`.
3. Prod ke liye design karo: private subnets + NAT ya VPC endpoints. Kaunse endpoints chahiye (ECR api, ECR dkr, S3,
   Secrets Manager, CloudWatch Logs)?
4. App ke liye alag DB user (sirf DML) aur Flyway ke liye alag user (DDL): kaise karoge? (D-052 known gap)

## Interview questions
- Terraform state kya hai, aur team mein usse kahan rakhte ho? Locking kyun?
- ECS execution role vs task role?
- Security group vs NACL? Stateful vs stateless?
- Secrets ko Terraform state se bahar kaise rakhte ho?
- Blue/green vs rolling deploy? Database migration ke saath zero-downtime kaise?
- NAT gateway kya karta hai aur kab zaroori hai?
- `-target` kab use karna theek hai? (yahan sirf pehli baar ECR ke liye, normal flow mein nahi)
