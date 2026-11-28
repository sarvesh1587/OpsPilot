package com.opspilot.location;

import java.time.LocalDate;

import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.location.LocationDtos.DayMap;
import com.opspilot.location.LocationDtos.Position;
import com.opspilot.location.LocationDtos.Route;
import com.opspilot.location.LocationDtos.SharingState;

/** Map, live technician location and day route (D-081). Section 22. */
@RestController
public class LocationController {

    private final LocationService service;

    public LocationController(LocationService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/map")
    @PreAuthorize("hasRole('MANAGER')")
    public DayMap dayMap(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate date) {
        return service.dayMap(date);
    }

    @GetMapping("/api/v1/technician/route")
    @PreAuthorize("hasRole('TECHNICIAN')")
    public Route route(@RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate date) {
        return service.myRoute(date);
    }

    @GetMapping("/api/v1/technician/location")
    @PreAuthorize("hasRole('TECHNICIAN')")
    public SharingState sharing() {
        return service.sharing();
    }

    @PutMapping("/api/v1/technician/location")
    @PreAuthorize("hasRole('TECHNICIAN')")
    public SharingState share(@Valid @RequestBody Position body) {
        return service.share(body);
    }

    @DeleteMapping("/api/v1/technician/location")
    @PreAuthorize("hasRole('TECHNICIAN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stopSharing() {
        service.stopSharing();
    }
}
