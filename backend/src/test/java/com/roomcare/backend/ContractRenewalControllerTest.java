package com.roomcare.backend;

import com.roomcare.backend.controller.ContractRenewalController;
import com.roomcare.backend.dto.contract.RenewalRequestResponse;
import com.roomcare.backend.entity.ContractRenewalStatus;
import com.roomcare.backend.entity.User;
import com.roomcare.backend.service.ContractRenewalService;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ContractRenewalControllerTest {
    private ContractRenewalService service;
    private MockMvc mvc;
    private User tenant;
    private User landlord;

    @BeforeEach
    void setUp() {
        service = mock(ContractRenewalService.class);
        tenant = user(20L);
        landlord = user(10L);
        mvc = MockMvcBuilders.standaloneSetup(new ContractRenewalController(service))
                .setCustomArgumentResolvers(new PrincipalResolver())
                .build();
    }

    @Test
    void tenantPostPassesAuthenticatedUserAndIdempotencyKey() throws Exception {
        var response = response(7L, ContractRenewalStatus.PENDING);
        when(service.request(eq(tenant), eq(100L), eq("778ed345-5f08-44ad-a696-1359f65a2c8c"), any()))
                .thenReturn(response);

        mvc.perform(post("/api/tenant/contracts/100/renewal-requests")
                        .header("Idempotency-Key", "778ed345-5f08-44ad-a696-1359f65a2c8c")
                        .requestAttr("principal", tenant)
                        .contentType("application/json").content("{\"message\":\"Please renew\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(7))
                .andExpect(jsonPath("$.data.status").value("PENDING"));

        verify(service).request(eq(tenant), eq(100L), eq("778ed345-5f08-44ad-a696-1359f65a2c8c"), any());
    }

    @Test
    void landlordDecisionPassesDecisionAndReturnsDraftReference() throws Exception {
        when(service.decide(eq(landlord), eq(7L), any())).thenReturn(response(7L, ContractRenewalStatus.APPROVED));

        mvc.perform(put("/api/landlord/contract-renewal-requests/7")
                        .requestAttr("principal", landlord)
                        .contentType("application/json")
                        .content("{\"status\":\"APPROVED\",\"responseNote\":\"Approved\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.renewalContractId").value(800));
    }

    private RenewalRequestResponse response(long id, ContractRenewalStatus status) {
        return new RenewalRequestResponse(id, 100L, "HD-100", 30L, "Tenant", 10L, "Landlord",
                "Property", "101", LocalDate.of(2026, 12, 31), status, null, null,
                status == ContractRenewalStatus.APPROVED ? 800L : null, "HD-RENEWAL",
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31), null, null);
    }

    private User user(long id) {
        User user = new User();
        user.setId(id);
        return user;
    }

    private class PrincipalResolver implements HandlerMethodArgumentResolver {
        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return parameter.hasParameterAnnotation(AuthenticationPrincipal.class);
        }

        @Override
        public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer container,
                                      NativeWebRequest request, WebDataBinderFactory binderFactory) {
            Long userId = request.getAttribute("principal", NativeWebRequest.SCOPE_REQUEST) == tenant
                    ? tenant.getId() : landlord.getId();
            return userId.equals(tenant.getId()) ? tenant : landlord;
        }
    }
}
