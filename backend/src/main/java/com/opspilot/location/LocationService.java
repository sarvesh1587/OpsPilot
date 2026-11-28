package com.opspilot.location;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.location.LocationDtos.DayMap;
import com.opspilot.location.LocationDtos.Position;
import com.opspilot.location.LocationDtos.Ref;
import com.opspilot.location.LocationDtos.Route;
import com.opspilot.location.LocationDtos.SharingState;
import com.opspilot.location.LocationDtos.Site;
import com.opspilot.location.LocationDtos.Stop;
import com.opspilot.location.LocationDtos.TechnicianPosition;

/**
 * Map of the day, technician live position and the technician's day route (D-081).
 * Every query is filtered by the tenant from the signed-in user's token; a technician only ever sees their own route.
 * Only the latest position is kept, and only while the technician shares it; positions older than
 * {@link #FRESH} are not shown (a phone that went off-line shouldn't look like someone standing still).
 */
@Service
public class LocationService {

    static final Duration FRESH = Duration.ofHours(12);

    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUser;
    private final Clock clock;

    public LocationService(JdbcTemplate jdbc, CurrentUserProvider currentUser, Clock clock) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.clock = clock;
    }

    @Transactional
    public SharingState share(Position p) {
        CurrentUser me = currentUser.require();
        Instant now = clock.instant();
        jdbc.update("""
                INSERT INTO technician_locations (tenant_id, user_id, latitude, longitude, accuracy_m, recorded_at)
                VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, user_id) DO UPDATE
                   SET latitude = EXCLUDED.latitude, longitude = EXCLUDED.longitude,
                       accuracy_m = EXCLUDED.accuracy_m, recorded_at = EXCLUDED.recorded_at""",
                me.requireTenantId(), me.userId(), p.latitude(), p.longitude(), p.accuracyMeters(), Timestamp.from(now));
        return new SharingState(true, now);
    }

    @Transactional
    public void stopSharing() {
        CurrentUser me = currentUser.require();
        jdbc.update("DELETE FROM technician_locations WHERE tenant_id = ? AND user_id = ?", me.requireTenantId(), me.userId());
    }

    public SharingState sharing() {
        CurrentUser me = currentUser.require();
        List<Instant> at = jdbc.query("SELECT recorded_at FROM technician_locations WHERE tenant_id = ? AND user_id = ?",
                (rs, i) -> rs.getTimestamp(1).toInstant(), me.requireTenantId(), me.userId());
        return at.isEmpty() ? new SharingState(false, null) : new SharingState(true, at.getFirst());
    }

    /** Office: the day's scheduled jobs with their sites, and where technicians are now. */
    public DayMap dayMap(LocalDate date) {
        UUID tenantId = currentUser.require().requireTenantId();
        ZoneId zone = zone(tenantId);
        LocalDate day = date != null ? date : LocalDate.now(clock.withZone(zone));
        List<Stop> jobs = stops(tenantId, zone, day, null);
        List<TechnicianPosition> technicians = jdbc.query("""
                SELECT u.id, u.full_name, l.latitude, l.longitude, l.accuracy_m, l.recorded_at
                  FROM technician_locations l
                  JOIN users u ON u.tenant_id = l.tenant_id AND u.id = l.user_id
                 WHERE l.tenant_id = ? AND u.role = 'TECHNICIAN' AND u.status = 'ACTIVE' AND l.recorded_at > ?
                 ORDER BY u.full_name""",
                (rs, i) -> new TechnicianPosition(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3),
                        rs.getBigDecimal(4), (Integer) rs.getObject(5), rs.getTimestamp(6).toInstant()),
                tenantId, Timestamp.from(clock.instant().minus(FRESH)));
        return new DayMap(day, zone.getId(), jobs, technicians);
    }

    /** Technician: their own visits of the day in time order (the order they drive). */
    public Route myRoute(LocalDate date) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        ZoneId zone = zone(tenantId);
        LocalDate day = date != null ? date : LocalDate.now(clock.withZone(zone));
        return new Route(day, zone.getId(), stops(tenantId, zone, day, me.userId()));
    }

    private List<Stop> stops(UUID tenantId, ZoneId zone, LocalDate day, UUID onlyTechnician) {
        Timestamp from = Timestamp.from(day.atStartOfDay(zone).toInstant());
        Timestamp to = Timestamp.from(day.plusDays(1).atStartOfDay(zone).toInstant());
        String mine = onlyTechnician == null ? "" : """
                  AND EXISTS (SELECT 1 FROM work_order_assignments m
                               WHERE m.tenant_id = w.tenant_id AND m.work_order_id = w.id
                                 AND m.technician_id = ? AND m.status IN ('PENDING', 'ACCEPTED'))""";
        Object[] args = onlyTechnician == null ? new Object[] {tenantId, to, from} : new Object[] {tenantId, to, from, onlyTechnician};
        Map<UUID, Stop> byId = new LinkedHashMap<>();
        Map<UUID, List<Ref>> techs = new LinkedHashMap<>();
        jdbc.query("""
                SELECT w.id, w.work_order_number, w.title, w.status, w.priority, w.scheduled_start, w.scheduled_end,
                       c.id AS cid, c.name AS cname, c.address_line1, c.address_line2, c.city, c.postal_code, c.phone,
                       c.latitude, c.longitude, u.id AS tid, u.full_name AS tname
                  FROM work_orders w
                  JOIN customers c ON c.tenant_id = w.tenant_id AND c.id = w.customer_id
                  LEFT JOIN work_order_assignments a ON a.tenant_id = w.tenant_id AND a.work_order_id = w.id
                       AND a.status IN ('PENDING', 'ACCEPTED')
                  LEFT JOIN users u ON u.tenant_id = a.tenant_id AND u.id = a.technician_id
                 WHERE w.tenant_id = ? AND w.scheduled_start < ? AND w.scheduled_end > ? AND w.status <> 'CANCELLED'
                """ + mine + """

                 ORDER BY w.scheduled_start, w.work_order_number, u.full_name""",
                (ResultSet rs) -> {
                    UUID id = rs.getObject("id", UUID.class);
                    byId.computeIfAbsent(id, k -> stop(rs, k));
                    UUID tid = rs.getObject("tid", UUID.class);
                    List<Ref> list = techs.computeIfAbsent(id, k -> new ArrayList<>());
                    if (tid != null) {
                        list.add(new Ref(tid, rs.getString("tname")));
                    }
                }, args);
        return byId.values().stream()
                .map(s -> new Stop(s.workOrderId(), s.reference(), s.title(), s.status(), s.priority(), s.scheduledStart(),
                        s.scheduledEnd(), s.customer(), List.copyOf(techs.get(s.workOrderId()))))
                .toList();
    }

    private static Stop stop(ResultSet rs, UUID id) {
        try {
            String address = Stream.of(rs.getString("address_line1"), rs.getString("address_line2"), rs.getString("city"),
                            rs.getString("postal_code"))
                    .filter(Objects::nonNull).filter(s -> !s.isBlank()).collect(Collectors.joining(", "));
            BigDecimal lat = rs.getBigDecimal("latitude");
            BigDecimal lng = rs.getBigDecimal("longitude");
            Site site = new Site(rs.getObject("cid", UUID.class), rs.getString("cname"), address.isEmpty() ? null : address,
                    rs.getString("phone"), lat, lng);
            return new Stop(id, "WO-%06d".formatted(rs.getLong("work_order_number")), rs.getString("title"),
                    rs.getString("status"), rs.getString("priority"), rs.getTimestamp("scheduled_start").toInstant(),
                    rs.getTimestamp("scheduled_end").toInstant(), site, List.of());
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private ZoneId zone(UUID tenantId) {
        return ZoneId.of(jdbc.queryForObject("SELECT time_zone FROM tenants WHERE id = ?", String.class, tenantId));
    }
}
