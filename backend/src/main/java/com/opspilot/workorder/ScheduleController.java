package com.opspilot.workorder;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.workorder.dto.ScheduleRequest;
import com.opspilot.workorder.dto.Views.CalendarEntry;
import com.opspilot.workorder.dto.Views.Ref;
import com.opspilot.workorder.dto.Views.WorkOrderResponse;
import com.opspilot.workorder.dto.VersionBody;

/** Scheduling. Staff endpoints: ADMIN and MANAGER; technician calendar: TECHNICIAN. Contract: section 11. */
@RestController
public class ScheduleController {

    private final ScheduleService service;

    public ScheduleController(ScheduleService service) {
        this.service = service;
    }

    @PutMapping("/api/v1/work-orders/{id}/schedule")
    @PreAuthorize("hasRole('MANAGER')")
    public WorkOrderResponse schedule(@PathVariable UUID id, @Valid @RequestBody ScheduleRequest body) {
        return service.schedule(id, body.start().toInstant(), body.end().toInstant(), body.version());
    }

    @PostMapping("/api/v1/work-orders/{id}/unschedule")
    @PreAuthorize("hasRole('MANAGER')")
    public WorkOrderResponse unschedule(@PathVariable UUID id, @Valid @RequestBody VersionBody body) {
        return service.unschedule(id, body.version());
    }

    @GetMapping("/api/v1/schedule")
    @PreAuthorize("hasRole('MANAGER')")
    public List<CalendarEntry> calendar(@RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) OffsetDateTime from,
                                        @RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) OffsetDateTime to,
                                        @RequestParam(required = false) UUID technicianId) {
        return service.calendar(from.toInstant(), to.toInstant(), technicianId);
    }

    @GetMapping("/api/v1/schedule/available-technicians")
    @PreAuthorize("hasRole('MANAGER')")
    public List<Ref> available(@RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) OffsetDateTime start,
                               @RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) OffsetDateTime end) {
        return service.availableTechnicians(start.toInstant(), end.toInstant());
    }

    @GetMapping("/api/v1/technician/schedule")
    @PreAuthorize("hasRole('TECHNICIAN')")
    public List<CalendarEntry> myCalendar(@RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) OffsetDateTime from,
                                          @RequestParam @DateTimeFormat(iso = ISO.DATE_TIME) OffsetDateTime to) {
        return service.myCalendar(from.toInstant(), to.toInstant());
    }
}
