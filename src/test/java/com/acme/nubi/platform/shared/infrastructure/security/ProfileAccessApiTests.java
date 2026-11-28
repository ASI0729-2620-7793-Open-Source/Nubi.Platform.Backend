package com.acme.nubi.platform.shared.infrastructure.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class ProfileAccessApiTests {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private AccessTokenFilter filter;

    private MockMvc mockMvc;
    private String owner;
    private String stranger;
    private int profileId;

    @BeforeEach
    void setUp() throws Exception {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).addFilters(filter).build();
        String email = "owner-" + UUID.randomUUID() + "@nubi.app";
        owner = signUp(email);
        stranger = signUp("other-" + UUID.randomUUID() + "@nubi.app");
        profileId = JsonPath.read(send(post("/api/v1/profiles"), owner,
                "{\"firstName\":\"Mati\",\"lastName\":\"Prueba\",\"age\":7,\"gender\":\"MALE\","
                        + "\"communicativeNeed\":\"PICTOGRAMS\",\"primaryCaregiverEmail\":\"" + email + "\"}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
    }

    @Test
    @DisplayName("Solo quien acompaña al niño accede a los datos de su perfil")
    void protectsProfileScopedRoutes() throws Exception {
        for (String path : new String[] {"/routine-steps", "/drawings", "/calm-sessions", "/favorite-resources"}) {
            send(get("/api/v1/profiles/" + profileId + path), owner, null).andExpect(status().isOk());
            send(get("/api/v1/profiles/" + profileId + path), stranger, null)
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("profile.access.denied"));
        }
        send(get("/api/v1/episode-records?profileId=" + profileId), stranger, null)
                .andExpect(status().isForbidden());
        send(get("/api/v1/calming-resources?profileId=" + profileId), stranger, null)
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Una cuenta ajena no crea ni cambia recursos del perfil, ni por id")
    void protectsResourcesByIdAndBody() throws Exception {
        String body = "{\"profileId\":" + profileId + ",\"resourceId\":1,\"startedBySos\":false}";
        send(post("/api/v1/calm-sessions"), stranger, body).andExpect(status().isForbidden());
        int sessionId = JsonPath.read(send(post("/api/v1/calm-sessions"), owner, body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(get("/api/v1/calm-sessions/" + sessionId), stranger, null).andExpect(status().isForbidden());
        send(patch("/api/v1/calm-sessions/" + sessionId), stranger, "{\"status\":\"FINISHED\"}")
                .andExpect(status().isForbidden());
        send(get("/api/v1/calm-sessions/" + sessionId), owner, null).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Se registra cuánto ayudó una sesión terminada")
    void ratesFinishedSessions() throws Exception {
        int sessionId = JsonPath.read(send(post("/api/v1/calm-sessions"), owner,
                "{\"profileId\":" + profileId + ",\"resourceId\":1}")
                .andReturn().getResponse().getContentAsString(), "$.id");
        String path = "/api/v1/calm-sessions/" + sessionId;
        String helped = "{\"effectiveness\":\"HELPED\"}";
        send(put(path + "/effectiveness"), owner, helped).andExpect(status().isConflict());
        send(patch(path), owner, "{\"status\":\"FINISHED\"}").andExpect(status().isOk());
        send(put(path + "/effectiveness"), owner, helped)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.effectiveness").value("HELPED"));
        send(get(path), owner, null).andExpect(jsonPath("$.effectiveness").value("HELPED"));
    }

    @Test
    @DisplayName("La galería guarda, lista y borra dibujos y rechaza otros contenidos")
    void keepsADrawingGallery() throws Exception {
        String path = "/api/v1/profiles/" + profileId + "/drawings";
        send(post(path), owner, "{\"imageData\":\"javascript:alert(1)\"}").andExpect(status().isBadRequest());
        int drawingId = JsonPath.read(send(post(path), owner, "{\"imageData\":\"data:image/png;base64,iVBORw0KGgo=\"}")
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.id");
        send(get(path), owner, null).andExpect(jsonPath("$[0].id").value(drawingId));
        send(delete(path + "/" + drawingId), stranger, null).andExpect(status().isForbidden());
        send(delete(path + "/" + drawingId), owner, null).andExpect(status().isNoContent());
    }

    private String signUp(String email) throws Exception {
        String response = mockMvc.perform(post("/api/v1/authentication/sign-up")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"fullName\":\"Cuenta Prueba\",\"password\":\"clave-de-prueba-1\"}"))
                .andReturn().getResponse().getContentAsString();
        return "Bearer " + JsonPath.<String>read(response, "$.token");
    }

    private org.springframework.test.web.servlet.ResultActions send(
            MockHttpServletRequestBuilder request, String token, String body) throws Exception {
        request.header("Authorization", token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }
}
