package com.opspilot.attachment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/**
 * Job photos, files and signatures (D-078). CoolAir: manager Ravi, technicians Tara (on the job) and Tom (not on it),
 * customer Hotel Taj with a GM login and customer Sharma with its own login. LiftCo: admin Anu.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class AttachmentIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    /** smallest real file starts: the server looks at these bytes, never at the name or the declared type */
    private static final byte[] JPEG = bytes(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0}, 200);
    private static final byte[] PNG = bytes(new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'}, 200);
    private static final byte[] PDF = bytes("%PDF-1.7\n".getBytes(StandardCharsets.US_ASCII), 200);

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Value("${opspilot.storage.dir}") private String storageDir;

    private String passwordHash;
    private String manager;
    private String liftCo;
    private String tara;
    private String tom;
    private String gm;
    private String sharmaLogin;
    private String job;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE work_order_attachments, work_order_assignments, work_orders, service_requests, "
                + "tenant_counters, assets, customer_users, customers, user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant lift = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        UUID taraId = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        staff(coolAir, "tom@coolair.in", UserRole.TECHNICIAN);
        staff(lift, "anu@liftco.in", UserRole.ADMIN);
        manager = login("coolair", "ravi@coolair.in");
        tara = login("coolair", "tara@coolair.in");
        tom = login("coolair", "tom@coolair.in");
        liftCo = login("liftco", "anu@liftco.in");

        String taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\"}"));
        String sharma = id(send(manager, "/api/v1/customers", "{\"type\":\"INDIVIDUAL\",\"name\":\"Sharma household\"}"));
        gm = customerLogin(taj, "gm@hoteltaj.in");
        sharmaLogin = customerLogin(sharma, "home@sharma.in");
        job = id(send(manager, "/api/v1/work-orders", """
                {"customerId":"%s","title":"AC leaking","description":"Lobby unit","priority":"HIGH",
                 "technicianIds":["%s"]}""".formatted(taj, taraId)));
        send(tara, "/api/v1/technician/work-orders/" + job + "/accept", null).andExpect(status().isOk());
    }

    @Test
    void technicianOnTheJobAddsPhotoAndEveryoneAllowedCanOpenIt() throws Exception {
        String photo = id(upload(tara, job, "PHOTO", file("before.jpg", "image/jpeg", JPEG), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("PHOTO"))
                .andExpect(jsonPath("$.fileName").value("before.jpg"))
                .andExpect(jsonPath("$.contentType").value("image/jpeg"))
                .andExpect(jsonPath("$.sizeBytes").value(JPEG.length))
                .andExpect(jsonPath("$.canDelete").value(true)));

        for (String who : new String[] {manager, tara, gm}) {
            mockMvc.perform(get(contentUrl(job, photo)).header("Authorization", who))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Content-Type", "image/jpeg"))
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("inline")))
                    .andExpect(content().bytes(JPEG));
        }
        list(manager, job).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].uploadedByName").value("tara"))
                .andExpect(jsonPath("$[0].canDelete").value(true));
        // the customer sees the photo but not who on the staff took it, and can't delete it
        list(gm, job).andExpect(jsonPath("$[0].uploadedByName").doesNotExist())
                .andExpect(jsonPath("$[0].canDelete").value(false));

        // the file really is on disk under the organization's folder, and the name from the user plays no part in it
        String key = jdbc.queryForObject("SELECT storage_key FROM work_order_attachments WHERE id = ?::uuid",
                String.class, photo);
        assertThat(key).endsWith(photo + ".jpg").doesNotContain("before");
        assertThat(Files.readAllBytes(Path.of(storageDir).resolve(key))).isEqualTo(JPEG);
    }

    @Test
    void otherOrganizationsOtherTechniciansAndOtherCustomersGet404() throws Exception {
        String photo = id(upload(tara, job, "PHOTO", file("a.jpg", "image/jpeg", JPEG), null));

        for (String outsider : new String[] {liftCo, tom, sharmaLogin}) {
            list(outsider, job).andExpect(status().isNotFound());
            mockMvc.perform(get(contentUrl(job, photo)).header("Authorization", outsider)).andExpect(status().isNotFound());
            mockMvc.perform(delete("/api/v1/work-orders/" + job + "/attachments/" + photo).header("Authorization", outsider))
                    .andExpect(status().isNotFound());
        }
        upload(liftCo, job, "PHOTO", file("x.jpg", "image/jpeg", JPEG), null).andExpect(status().isNotFound());
        upload(tom, job, "PHOTO", file("x.jpg", "image/jpeg", JPEG), null).andExpect(status().isNotFound());

        // LiftCo's own job can't be used to reach CoolAir's attachment either
        String liftCustomer = id(send(liftCo, "/api/v1/customers", "{\"type\":\"INDIVIDUAL\",\"name\":\"Lift customer\"}"));
        String liftJob = id(send(liftCo, "/api/v1/work-orders", """
                {"customerId":"%s","title":"Lift job","description":"Check","priority":"LOW"}""".formatted(liftCustomer)));
        mockMvc.perform(get(contentUrl(liftJob, photo)).header("Authorization", liftCo)).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM work_order_attachments", Integer.class)).isEqualTo(1);
    }

    @Test
    void customersCanOnlyLookAndNeverSeeOfficeFiles() throws Exception {
        String pdf = id(upload(manager, job, "FILE", file("quote.pdf", "application/pdf", PDF), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("application/pdf")));
        upload(manager, job, "PHOTO", file("site.png", "image/png", PNG), null).andExpect(status().isCreated());

        mockMvc.perform(get(contentUrl(job, pdf)).header("Authorization", manager))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment")));
        list(gm, job).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].kind").value("PHOTO"));
        mockMvc.perform(get(contentUrl(job, pdf)).header("Authorization", gm)).andExpect(status().isNotFound());
        upload(gm, job, "PHOTO", file("mine.jpg", "image/jpeg", JPEG), null).andExpect(status().isNotFound());

        // technicians add photos, not documents
        upload(tara, job, "FILE", file("t.pdf", "application/pdf", PDF), null).andExpect(status().isUnprocessableContent());
        list(tara, job).andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void fileTypeComesFromTheBytesNotTheNameOrHeader() throws Exception {
        byte[] html = "<html><script>alert(1)</script></html>".getBytes(StandardCharsets.UTF_8);
        upload(manager, job, "PHOTO", file("cat.jpg", "image/jpeg", html), null)
                .andExpect(status().isBadRequest());
        upload(manager, job, "FILE", file("doc.pdf", "application/pdf", html), null)
                .andExpect(status().isBadRequest());
        // a PDF is fine as a document but not as a photo
        upload(manager, job, "PHOTO", file("p.jpg", "image/jpeg", PDF), null).andExpect(status().isBadRequest());
        // a real PNG sent with a lying name and type is stored as what it is
        upload(manager, job, "PHOTO", file("photo.gif", "image/gif", PNG), null)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.contentType").value("image/png"));
        upload(manager, job, "PHOTO", file("empty.jpg", "image/jpeg", new byte[0]), null).andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM work_order_attachments", Integer.class)).isEqualTo(1);
    }

    @Test
    void filesOver10MbAreRefused() throws Exception {
        byte[] big = bytes(JPEG, (int) AttachmentService.MAX_BYTES + 1);
        upload(manager, job, "PHOTO", file("big.jpg", "image/jpeg", big), null)
                .andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM work_order_attachments", Integer.class)).isZero();
    }

    @Test
    void signatureNeedsAStartedJobAndANameAndSigningAgainReplacesIt() throws Exception {
        upload(tara, job, "SIGNATURE", file("sig.png", "image/png", PNG), "Mr Mehta")
                .andExpect(status().isUnprocessableContent()); // job not started yet
        send(tara, "/api/v1/technician/work-orders/" + job + "/start", null).andExpect(status().isOk());
        upload(tara, job, "SIGNATURE", file("sig.png", "image/png", PNG), " ").andExpect(status().isBadRequest());

        String first = id(upload(tara, job, "SIGNATURE", file("sig.png", "image/png", PNG), "Mr Mehta")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.signedByName").value("Mr Mehta"))
                .andExpect(jsonPath("$.fileName").value("signature.png"))
                .andExpect(jsonPath("$.canDelete").value(false)));
        String firstKey = jdbc.queryForObject("SELECT storage_key FROM work_order_attachments WHERE id = ?::uuid",
                String.class, first);
        id(upload(tara, job, "SIGNATURE", file("sig2.png", "image/png", PNG), "Mrs Mehta").andExpect(status().isCreated()));

        list(gm, job).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].kind").value("SIGNATURE"))
                .andExpect(jsonPath("$[0].signedByName").value("Mrs Mehta"));
        assertThat(Files.exists(Path.of(storageDir).resolve(firstKey))).isFalse();
        // only staff take a signature; the customer login can't put one there itself
        upload(gm, job, "SIGNATURE", file("sig.png", "image/png", PNG), "GM").andExpect(status().isNotFound());
    }

    @Test
    void techniciansDeleteOnlyTheirOwnPhotosWhileTheJobIsOpenAndTheOfficeDeletesAnything() throws Exception {
        String mine = id(upload(tara, job, "PHOTO", file("a.jpg", "image/jpeg", JPEG), null));
        String office = id(upload(manager, job, "PHOTO", file("b.jpg", "image/jpeg", JPEG), null));
        String key = jdbc.queryForObject("SELECT storage_key FROM work_order_attachments WHERE id = ?::uuid",
                String.class, mine);

        list(tara, job).andExpect(jsonPath("$[?(@.id=='%s')].canDelete".formatted(office)).value(false));
        mockMvc.perform(delete("/api/v1/work-orders/" + job + "/attachments/" + office).header("Authorization", tara))
                .andExpect(status().isUnprocessableContent());
        mockMvc.perform(delete("/api/v1/work-orders/" + job + "/attachments/" + mine).header("Authorization", tara))
                .andExpect(status().isNoContent());
        assertThat(Files.exists(Path.of(storageDir).resolve(key))).isFalse();

        mockMvc.perform(delete("/api/v1/work-orders/" + job + "/attachments/" + office).header("Authorization", manager))
                .andExpect(status().isNoContent());
        list(manager, job).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void cancelledJobsTakeNothingNew() throws Exception {
        send(manager, "/api/v1/work-orders/" + job + "/cancel", "{\"version\":%d,\"reason\":\"Duplicate\"}"
                .formatted(jdbc.queryForObject("SELECT version FROM work_orders WHERE id = ?::uuid", Long.class, job)))
                .andExpect(status().isOk());
        upload(manager, job, "PHOTO", file("a.jpg", "image/jpeg", JPEG), null).andExpect(status().isUnprocessableContent());
    }

    @Test
    void cleanNameDropsPathsAndOddCharacters() {
        assertThat(AttachmentService.cleanName("C:\\Users\\me\\..\\pic<1>.jpg", AttachmentKind.PHOTO, "image/jpeg"))
                .isEqualTo("pic1.jpg");
        assertThat(AttachmentService.cleanName("../../etc/passwd", AttachmentKind.FILE, "application/pdf"))
                .isEqualTo("passwd");
        assertThat(AttachmentService.cleanName("", AttachmentKind.PHOTO, "image/png")).isEqualTo("photo.png");
    }

    // ---------------- helpers ----------------

    private static byte[] bytes(byte[] head, int size) {
        byte[] b = Arrays.copyOf(head, Math.max(size, head.length));
        Arrays.fill(b, head.length, b.length, (byte) 7);
        return b;
    }

    private static MockMultipartFile file(String name, String type, byte[] data) {
        return new MockMultipartFile("file", name, type, data);
    }

    private static String contentUrl(String wo, String attachment) {
        return "/api/v1/work-orders/" + wo + "/attachments/" + attachment + "/content";
    }

    private ResultActions upload(String token, String wo, String kind, MockMultipartFile file, String signedBy)
            throws Exception {
        var request = multipart("/api/v1/work-orders/" + wo + "/attachments").file(file).param("kind", kind)
                .header("Authorization", token);
        if (signedBy != null) {
            request.param("signedByName", signedBy);
        }
        return mockMvc.perform(request);
    }

    private ResultActions list(String token, String wo) throws Exception {
        return mockMvc.perform(get("/api/v1/work-orders/" + wo + "/attachments").header("Authorization", token));
    }

    private UUID staff(Tenant tenant, String email, UserRole role) {
        return userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash,
                email.substring(0, email.indexOf('@')), role)).getId();
    }

    private String login(String org, String email) throws Exception {
        return LoginHelper.bearerForTenantUser(mockMvc, org, email, PASSWORD);
    }

    private ResultActions send(String token, String path, String json) throws Exception {
        var request = post(path).header("Authorization", token);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mockMvc.perform(request);
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String customerLogin(String customerId, String email) throws Exception {
        String body = send(manager, "/api/v1/customers/" + customerId + "/logins",
                "{\"fullName\":\"GM\",\"email\":\"%s\"}".formatted(email))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.invitation.setupUrl");
        String raw = url.substring(url.indexOf("#token=") + "#token=".length());
        mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(raw, PASSWORD)))
                .andExpect(status().isNoContent());
        return login("coolair", email);
    }
}
