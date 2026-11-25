# Milestone 8 walkthrough: work orders and technicians

Approved request ab ek **job** banti hai, aur technicians us pe kaam karte hain:

```
Ravi --POST /work-orders/from-service-request {SR-000001, [Tara, Tom]}--> WO-000001 OPEN, Tara PENDING, Tom PENDING
Tara --accept--> ACCEPTED        Tom --decline "On leave"--> DECLINED (job uske list se gayab)
Tara --start--> WO IN_PROGRESS   Tara --complete "Replaced drain pipe"--> COMPLETED
GM (Hotel Taj) --GET /portal/work-orders--> COMPLETED, technician: Tara, notes
```

---

## 1. Two state machines, not one

Job ka status: `OPEN -> IN_PROGRESS -> COMPLETED` (ya `CANCELLED`).
Har technician ka assignment: `PENDING -> ACCEPTED / DECLINED / REMOVED`.

Kyun alag? Ek job pe 2 technicians: Tara ne accept kiya, Tom ne decline. Agar job ka ek hi status hota ("ACCEPTED"?) toh
yeh batana impossible hota ki kisne accept kiya. **Per-person state, per-person row.**

---

## 2. Aggregate root

```java
@OneToMany(mappedBy = "workOrder", cascade = CascadeType.ALL)
private List<WorkOrderAssignment> assignments = new ArrayList<>();

public void assign(UUID technicianId, UUID by, Instant at) { ... }
public void accept(UUID technicianId, Instant at) { requireNotFinished("accepted"); onJob(technicianId).accept(at); }
```
- `WorkOrder` **aggregate root** hai: assignments sirf iske methods se badalte hain. Koi service seedha
  `assignment.setStatus(...)` nahi kar sakti (setter hai hi nahi; methods package-private hain).
- Saare rules ek class mein: "cancelled job pe assign nahi", "start ke baad decline nahi", "running job ka akela technician
  remove nahi".
- D-018 ("plain UUIDs, no JPA relationships") **modules ke beech** ke liye tha. Ek module ke andar, ek aggregate ke andar
  `@OneToMany` bilkul theek hai.

---

## 3. Pessimistic lock: two technicians press "start" together

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select w from WorkOrder w where w.id = :id and w.tenantId = :tenantId")
Optional<WorkOrder> findForUpdate(UUID id, UUID tenantId);
```
Tara aur Tom same second pe start dabate hain:
1. Tara ki request row lock leti hai, status OPEN dekhti hai, IN_PROGRESS karti hai, commit.
2. Tom ki request lock ke liye **wait** karti hai, phir IN_PROGRESS dekhti hai → `422 "Only OPEN jobs can be started"`.

Test `twoTechniciansStartingAtOnceOnlyOneSucceeds` 2 threads se yahi karta hai: result exactly `[200, 422]`.

**Optimistic (`@Version`) kaafi kyun nahi?** Assignment badalne se WorkOrder ka `version` nahi badhta (child table change hai).
Toh "manager Tom ko remove kare" aur "Tom accept kare" dono pass ho sakte the. Lock se yeh ek ke baad ek hote hain.

Interview line: **"Optimistic locking for user edits on screens (version from client), pessimistic locking for short
server-side state transitions where conflicts are likely."**

---

## 4. Who sees what (D-033)

```java
private static WorkOrder visibleTo(Optional<WorkOrder> found, UUID id, UUID technicianId) {
    return found.filter(w -> w.assignmentOf(technicianId).map(a -> a.getStatus().isOnJob()).orElse(false))
                .orElseThrow(() -> new ResourceNotFoundException("Work order", id));
}
```
- Technician id **hamesha JWT se** (`me.userId()`), kabhi URL ya body se nahi. Tina (assigned nahi) ko job ka id pata ho,
  tab bhi 404.
- Technician ko customer ka phone/address dikhta hai (site pe jaana hai), par internal notes nahi.
- Customer ko sirf un technicians ke naam dikhte hain jinhone accept kiya; decline reasons nahi.

Teen audiences, teen response shapes (`WorkOrderResponse`, `TechnicianJob`, `PortalWorkOrder`). Ek hi DTO sabko dena =
data leak ka sabse common tareeka.

---

## 5. Validating ids from the body

```java
Map<UUID, EmployeeRef> found = employees.findAll(tenantId, distinct);
if (employee == null) throw new ResourceNotFoundException("Technician", technicianId);      // other org / customer login
if (!employee.isActiveTechnician()) throw new BusinessRuleViolationException(...);           // manager, disabled
```
`technicianIds` body mein aate hain, toh har ek check: same organization, role TECHNICIAN, ACTIVE. Ek query mein saare
(`findByTenantIdAndRoleInAndIdIn`), loop mein nahi.

---

## Practice tasks

1. **Easy:** Test likho: technician `COMPLETED` job ko dobara complete kare → 422.
2. **Medium:** "Lead technician" add karo: sirf lead complete kar sake. Schema mein kya badlega? Rule kis class mein jaayega?
3. **Think:** Tara ka account disable ho gaya jab woh ek IN_PROGRESS job pe akeli thi. Kya hona chahiye? (Hint: M4 ka
   `UserDeactivatedEvent` sun sakte ho.)

## Interview questions

- What is an aggregate root? Why do assignments live inside WorkOrder?
- Pessimistic vs optimistic locking: where did you use which, and why?
- How do you stop a technician from acting on a job they're not assigned to?
- Why three different response DTOs for one entity?
