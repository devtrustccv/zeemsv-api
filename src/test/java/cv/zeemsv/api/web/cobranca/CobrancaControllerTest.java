package cv.zeemsv.api.web.cobranca;

import com.fasterxml.jackson.databind.ObjectMapper;
import cv.zeemsv.api.application.cobranca.service.CobrancaService;
import cv.zeemsv.api.exceptions.BusinessException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CobrancaControllerTest {
    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"application/octet-stream", "application/json", "text/plain"})
    void acceptsJsonInMultipartPart(String contentType) throws Exception {
        var service = mock(CobrancaService.class);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var controller = new CobrancaController(service,
                new ObjectMapper().findAndRegisterModules(), factory.getValidator());
            var mvc = MockMvcBuilders.standaloneSetup(controller).build();
            var ficheiro = new MockMultipartFile("ficheiro", "comprovativo.pdf", "application/pdf", new byte[]{1});
            mvc.perform(multipart("/api/v1/cobrancas/1/comprovativo-pagamento")
                    .file(new MockMultipartFile("dados", "", contentType,
                        "{\"user\":\"teste\",\"valor\":10.50}".getBytes(java.nio.charset.StandardCharsets.UTF_8)))
                    .file(ficheiro))
                .andExpect(status().isCreated());
            verify(service).receberComprovativoPagamento(eq(1),
                argThat(dto -> "teste".equals(dto.getUser()) && dto.getValor().toPlainString().equals("10.50")), eq(ficheiro));
        }
    }

    @Test
    void rejectsInvalidJsonAndInvalidFieldsBeforeCallingService() {
        var service = mock(CobrancaService.class);
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var controller = new CobrancaController(service,
                new ObjectMapper().findAndRegisterModules(), factory.getValidator());
            assertThrows(BusinessException.class, () -> controller.receberComprovativoPagamento(1, "{", null));
            assertThrows(BusinessException.class, () -> controller.receberComprovativoPagamento(1, "null", null));
            assertThrows(ConstraintViolationException.class,
                () -> controller.receberComprovativoPagamento(1, "{\"user\":\"\",\"valor\":0}", null));
            verifyNoInteractions(service);
        }
    }
}
