package cv.zeemsv.api.web.cobranca;

import cv.zeemsv.api.application.cobranca.dto.ComprovativoPagamentoResponseDTO;
import cv.zeemsv.api.application.cobranca.dto.ComprovativoPagamentoRequestDTO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import cv.zeemsv.api.exceptions.BusinessException;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import cv.zeemsv.api.application.cobranca.service.CobrancaService;
import cv.zeemsv.api.interfaces.dto.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/cobrancas")
@RequiredArgsConstructor
public class CobrancaController {
    private final CobrancaService cobrancaService;
    private final ObjectMapper objectMapper;
    private final Validator validator;

    @PostMapping(value = "/{idCobranca}/comprovativo-pagamento", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ComprovativoPagamentoResponseDTO>> receberComprovativoPagamento(
        @PathVariable Integer idCobranca,
        @RequestPart("dados") String dados,
        @RequestPart("ficheiro") MultipartFile ficheiro
    ) {
        ComprovativoPagamentoRequestDTO dto;
        try {
            dto = objectMapper.readValue(dados, ComprovativoPagamentoRequestDTO.class);
        } catch (JsonProcessingException ex) {
            throw new BusinessException("O campo dados deve conter JSON valido.", ex);
        }
        if (dto == null) {
            throw new BusinessException("O campo dados deve conter um objeto JSON.");
        }
        var violations = validator.validate(dto);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException(violations);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Pagamento pendente de validacao criado com sucesso",
            cobrancaService.receberComprovativoPagamento(idCobranca, dto, ficheiro)));
    }
}
