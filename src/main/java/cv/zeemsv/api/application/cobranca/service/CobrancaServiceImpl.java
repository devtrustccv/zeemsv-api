package cv.zeemsv.api.application.cobranca.service;

import cv.zeemsv.api.application.audit.dto.AuditContext;
import cv.zeemsv.api.application.audit.dto.TransactionAuditRequestDTO;
import cv.zeemsv.api.application.audit.entity.ChangeLogsItem;
import cv.zeemsv.api.application.audit.service.ChangeLogsService;
import cv.zeemsv.api.application.audit.service.TransactionAuditService;
import cv.zeemsv.api.application.cobranca.dto.CobrancaInvestidorResponseDTO;
import cv.zeemsv.api.application.cobranca.dto.CobrancaPagamentoResponseDTO;
import cv.zeemsv.api.application.cobranca.dto.CobrancaPrestacaoResponseDTO;
import cv.zeemsv.api.application.cobranca.dto.CobrancaTaxaResponseDTO;
import cv.zeemsv.api.application.cobranca.dto.CriarPagamentoRequestDTO;
import cv.zeemsv.api.application.cobranca.dto.PagamentoIntencaoStatusResponseDTO;
import cv.zeemsv.api.application.cobranca.dto.RealizarPagamentoRequestDTO;
import cv.zeemsv.api.application.cobranca.dto.RealizarPagamentoResponseDTO;
import cv.zeemsv.api.application.domain.DomainDescriptionHelper;
import cv.zeemsv.api.application.paymentgateway.dto.PaymentGatewayPaymentRequestDTO;
import cv.zeemsv.api.application.paymentgateway.dto.PaymentGatewayPaymentResponseDTO;
import cv.zeemsv.api.application.paymentgateway.dto.PaymentGatewayPaymentValidationRequestDTO;
import cv.zeemsv.api.exceptions.BusinessException;
import cv.zeemsv.api.application.cobranca.dto.ComprovativoPagamentoResponseDTO;
import cv.zeemsv.api.application.cobranca.dto.ComprovativoPagamentoRequestDTO;
import cv.zeemsv.api.domain.documento.business.DocumentoBus;
import cv.zeemsv.api.domain.documento.dto.UploadDTO;
import cv.zeemsv.api.infrastructure.entity.ZeeTDocRelacaoEntity;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.web.multipart.MultipartFile;
import cv.zeemsv.api.infrastructure.entity.ZeeTCobrancaEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTCobrancaPrestacaoEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTCobrancaTaxaEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTPagamentoEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTPagamentoIntencaoCobrancaEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTPagamentoIntencaoEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTPagamentoTaxaEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTInvestidorEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTSolicitacaoCobrancaEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTSolicitacaoTaxaEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTTaxaEntity;
import cv.zeemsv.api.infrastructure.entity.ZeeTTpSolicTaxaEntity;
import cv.zeemsv.api.infrastructure.repository.ZeeTCobrancaPrestacaoRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTCobrancaRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTCobrancaTaxaRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTInvestidorRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTPagamentoRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTPagamentoTaxaRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTSolicitacaoCobrancaRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTSolicitacaoTaxaRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTTaxaRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTTpSolicTaxaRepository;
import cv.zeemsv.api.infrastructure.client.PaymentGatewayPaymentClient;
import cv.zeemsv.api.infrastructure.repository.ZeeTPagamentoIntencaoCobrancaRepository;
import cv.zeemsv.api.infrastructure.repository.ZeeTPagamentoIntencaoRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
@RequiredArgsConstructor
@Log4j2
public class CobrancaServiceImpl implements CobrancaService {
    private static final String ESTADO_ATIVO = "A";
    private static final String ESTADO_PENDENTE = "PENDENTE";
    private static final String MOTIVO_EM_ANALISE = "Comprovativo de pagamento em análise.";
    private static final String MOTIVO_SEM_DIVIDA = "Sem dívida pendente.";
    private static final String ESTADO_PAGO = "PAGO";
    private static final String ESTADO_FALHADO = "FALHADO";
    private static final String ESTADO_EXPIRADO = "EXPIRADO";
    private static final long PAYMENT_GATEWAY_INTENTION_TIMEOUT_MINUTES = 10;
    private static final String FORMA_PAGAMENTO_VINT4 = "VINT4";
    private static final String PAYMENT_GATEWAY_PAYMENT_TYPE = "2";
    private static final String ORIGEM_PAGAMENTO_PORTAL = "Portal";
    private static final String USER_PAYMENT_GATEWAY = "payment-gateway";
    private static final String FLAG_INTEGRACAO_TRUE = "true";
    private static final String PAYMENT_GATEWAY_CHANNEL_CODE = "1052";
    private static final String PAYMENT_GATEWAY_STATUS_SUCCESS = "1";
    private static final String PAYMENT_GATEWAY_STATUS_SUCCESS_LEGACY = "SUCCESS";
    private static final String PAYMENT_GATEWAY_EMAIL = "info@azeemsv.cv";
    private static final String PAYMENT_GATEWAY_BILL_ADDR_COUNTRY = "238";
    private static final String PAYMENT_GATEWAY_BILL_ADDR_CITY = "MINDELO";
    private static final String PAYMENT_GATEWAY_BILL_ADDR_LINE1 = "CHA DE CRICKET - MINDELO - SÃO VICENTE";
    private static final String PAYMENT_GATEWAY_BILL_ADDR_POST_CODE = "977";

    private final ZeeTCobrancaRepository cobrancaRepository;
    private final DocumentoBus documentoBus;
    private final ZeeTCobrancaPrestacaoRepository prestacaoRepository;
    private final ZeeTCobrancaTaxaRepository cobrancaTaxaRepository;
    private final ZeeTPagamentoRepository pagamentoRepository;
    private final ZeeTPagamentoTaxaRepository pagamentoTaxaRepository;
    private final ZeeTPagamentoIntencaoRepository pagamentoIntencaoRepository;
    private final ZeeTPagamentoIntencaoCobrancaRepository pagamentoIntencaoCobrancaRepository;
    private final ZeeTSolicitacaoCobrancaRepository solicitacaoCobrancaRepository;
    private final ZeeTSolicitacaoTaxaRepository solicitacaoTaxaRepository;
    private final ZeeTTpSolicTaxaRepository tpSolicTaxaRepository;
    private final ZeeTTaxaRepository taxaRepository;
    private final ZeeTInvestidorRepository investidorRepository;
    private final DomainDescriptionHelper domainHelper;
    private final ChangeLogsService changeLogsService;
    private final TransactionAuditService transactionAuditService;
    private final PaymentGatewayPaymentClient paymentGatewayPaymentClient;

    @Override
    @Transactional
    public ComprovativoPagamentoResponseDTO receberComprovativoPagamento(Integer idCobranca, ComprovativoPagamentoRequestDTO dto, MultipartFile ficheiro) {
        if (ficheiro == null || ficheiro.isEmpty()) {
            throw new BusinessException("O comprovativo de pagamento e obrigatorio.");
        }
        ZeeTCobrancaEntity cobranca = cobrancaRepository.findByIdForPagamento(idCobranca)
            .orElseThrow(() -> new EntityNotFoundException("Cobranca nao encontrada: " + idCobranca));
        BigDecimal valor = dto.getValor();
        if (valor == null) {
            valor = dto.getIdPrestacao() == null
                ? calcularDividaAtual(cobranca)
                : calcularDividaPrestacao(findPrestacaoForPagamento(idCobranca, dto.getIdPrestacao()))
                    .min(calcularDividaAtual(cobranca));
        }
        validateValorPagamento(valor, cobranca, dto.getIdPrestacao());
        validarSemComprovativoEmAnalise(idCobranca, dto.getIdPrestacao());
        if (dto.getDataPagamento() == null || dto.getDataPagamento().isAfter(LocalDate.now())) {
            throw new BusinessException("Data do pagamento invalida.");
        }

        CriarPagamentoRequestDTO request = new CriarPagamentoRequestDTO();
        request.setIdCobranca(idCobranca);
        request.setIdPrestacao(dto.getIdPrestacao());
        request.setValor(valor);
        request.setUser(dto.getUser());
        request.setReferencia(dto.getReferencia());
        ZeeTPagamentoEntity pagamento = buildPagamento(request, cobranca, findSolicTaxa(cobranca.getIdSolicTaxa()), List.of());
        pagamento.setDmEstadoPag(ESTADO_PENDENTE);
        pagamento.setValorPago("0");
        pagamento.setDataPagamento(dto.getDataPagamento());
        pagamento.setFormaPagamento(dto.getFormaPagamento());
        pagamento.setBanco(dto.getBanco());
        pagamento.setFlagIntegracao("false");
        pagamento.setDataIntegracao(null);
        pagamento.setUserIntegracao(null);
        pagamento = pagamentoRepository.save(pagamento);

        ZeeTDocRelacaoEntity documento = new ZeeTDocRelacaoEntity();
        documento.setTipoRelacao("PAGAMENTO");
        documento.setIdRelacao(BigDecimal.valueOf(pagamento.getId()));
        documento.setDescricao("Comprovativo de pagamento");
        String basePath = DocumentoBus.getBasePathForModuloOrObject("PAGAMENTO", pagamento.getId().toString());
        UploadDTO upload = new UploadDTO(ficheiro, "comprovativo_pagamento_" + java.util.UUID.randomUUID(), basePath, documento);
        if (upload.getFullPath().length() > 1000 || upload.getFilename().contains("/") || upload.getFilename().contains("\\")) {
            throw new BusinessException("Nome do ficheiro invalido.");
        }
        documentoBus.saveOrUpdate(upload, dto.getUser());
        pagamento.setPathComprovativoPagamento(upload.getFullPath());
        pagamentoRepository.save(pagamento);

        ComprovativoPagamentoResponseDTO response = new ComprovativoPagamentoResponseDTO();
        response.setIdCobranca(idCobranca);
        response.setIdPagamento(pagamento.getId());
        response.setIdPrestacao(pagamento.getIdPrestacao());
        response.setDmEstadoPag(pagamento.getDmEstadoPag());
        response.setPathComprovativoPagamento(pagamento.getPathComprovativoPagamento());
        return response;
    }

    @Override
    @Transactional
    public RealizarPagamentoResponseDTO realizarPagamento(RealizarPagamentoRequestDTO dto) {
        List<Integer> idsCobranca = normalizeIdsCobranca(dto.getIdsCobranca());
        List<Integer> idsPrestacao = normalizeIdsPrestacao(dto.getIdsPrestacao());
        log.info("Realizar pagamento - inicio. idsCobranca={}, idsPrestacao={}", idsCobranca, idsPrestacao);

        List<ZeeTCobrancaEntity> cobrancas = findCobrancasForPagamento(idsCobranca);
        List<ZeeTCobrancaPrestacaoEntity> prestacoes = findPrestacoesForPagamento(idsCobranca, idsPrestacao);
        if (prestacoes.isEmpty()) {
            cobrancas.forEach(cobranca -> validarSemComprovativoEmAnalise(cobranca.getId(), null));
        } else {
            prestacoes.forEach(prestacao -> validarSemComprovativoEmAnalise(prestacao.getIdCobranca(), prestacao.getId()));
        }
        BigDecimal valorTotalPagamento = prestacoes.isEmpty()
            ? calcularValorTotalDivida(cobrancas)
            : calcularValorTotalPrestacoes(prestacoes);
        if (valorTotalPagamento.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("As cobrancas ou prestacoes indicadas nao possuem divida pendente.");
        }

        log.info(
            "Realizar pagamento - itens encontrados. idsCobranca={}, idsPrestacao={}, valorTotalPagamento={}",
            idsCobranca,
            idsPrestacao,
            valorTotalPagamento
        );

        PaymentGatewayPaymentRequestDTO gatewayRequest = toPaymentGatewayRequest(idsCobranca, valorTotalPagamento);
        log.info(
            "Realizar pagamento - request gateway. transactionId={}, total={}, paymentType={}, email={}, billAddrCountry={}, billAddrCity={}, billAddrPostCode={}",
            gatewayRequest.getTransactionId(),
            gatewayRequest.getTotal(),
            gatewayRequest.getPaymentType(),
            gatewayRequest.getEmail(),
            gatewayRequest.getBillAddrCountry(),
            gatewayRequest.getBillAddrCity(),
            gatewayRequest.getBillAddrPostCode()
        );

        PaymentGatewayPaymentResponseDTO gatewayResponse = paymentGatewayPaymentClient.createPayment(
            gatewayRequest
        );
        ZeeTPagamentoIntencaoEntity intencao = savePagamentoIntencao(gatewayRequest, gatewayResponse, cobrancas, prestacoes);

        RealizarPagamentoResponseDTO response = new RealizarPagamentoResponseDTO();
        response.setIntentionId(gatewayResponse.getIntentionId());
        response.setLinkPayment(gatewayResponse.getPaymentUrl());
        response.setExpiresAt(intencao.getDataExpiracao());
        response.setExpiresInSeconds(PAYMENT_GATEWAY_INTENTION_TIMEOUT_MINUTES * 60);
        log.info(
            "Realizar pagamento - resposta gateway. intentionId={}, linkPaymentPresente={}",
            response.getIntentionId(),
            response.getLinkPayment() != null && !response.getLinkPayment().isBlank()
        );
        return response;
    }

    @Override
    @Transactional
    public CobrancaPagamentoResponseDTO criarPagamento(CriarPagamentoRequestDTO dto) {
        ZeeTCobrancaEntity cobranca = cobrancaRepository.findById(dto.getIdCobranca())
            .orElseThrow(() -> new BusinessException("Cobranca nao encontrada: " + dto.getIdCobranca()));
        validateValorPagamento(dto.getValor(), cobranca, dto.getIdPrestacao());
        if (!paymentGatewayPaymentClient.validatePayment(dto.getIntentionId())) {
            throw new BusinessException("Pagamento nao validado pelo gateway.");
        }

        List<ZeeTCobrancaTaxaEntity> cobrancaTaxas = cobrancaTaxaRepository.findByIdCobrancaOrderByIdAsc(cobranca.getId());
        return createPagamentoConfirmado(dto, cobranca, cobrancaTaxas);
    }

    @Override
    @Transactional
    public List<CobrancaPagamentoResponseDTO> confirmarPagamento(PaymentGatewayPaymentValidationRequestDTO dto) {
        return confirmarPagamentoResult(dto).pagamentos();
    }

    @Override
    @Transactional
    public String confirmarPagamentoERetornarIntentionId(PaymentGatewayPaymentValidationRequestDTO dto) {
        return confirmarPagamentoResult(dto).intentionId();
    }

    private PagamentoConfirmacaoResult confirmarPagamentoResult(PaymentGatewayPaymentValidationRequestDTO dto) {
        normalizeGatewayCallback(dto);
        validateGatewayCallback(dto);
        log.info(
            "Confirmar pagamento callback recebido - transactionId: {}, status: [{}], statusLength: {}, channelCode: {}, merchantRef: {}, merchantSession: {}, fingerprintPresent: {}, fingerprintLength: {}, fingerprintContainsPlus: {}, fingerprintContainsSpace: {}",
            dto.getTransactionId(),
            dto.getStatus(),
            dto.getStatus() == null ? null : dto.getStatus().length(),
            dto.getChannelCode(),
            dto.getMerchantRespMerchantRef(),
            dto.getMerchantRespMerchantSession(),
            dto.getFingerprint() != null && !dto.getFingerprint().isBlank(),
            dto.getFingerprint() == null ? null : dto.getFingerprint().length(),
            dto.getFingerprint() != null && dto.getFingerprint().contains("+"),
            dto.getFingerprint() != null && dto.getFingerprint().contains(" ")
        );
        ZeeTPagamentoIntencaoEntity intencao = findPagamentoIntencao(dto.getTransactionId());
        List<ZeeTPagamentoIntencaoCobrancaEntity> relacoes = pagamentoIntencaoCobrancaRepository
            .findByIdIntencaoOrderByIdAsc(intencao.getId());
        log.info(
            "Confirmar pagamento intencao encontrada - id: {}, intentionId: {}, transactionId: {}, estadoAtual: {}, dataHoraRegisto: {}, dataExpiracao: {}, relacoes: {}",
            intencao.getId(),
            intencao.getIntentionId(),
            intencao.getTransactionId(),
            intencao.getDmEstado(),
            intencao.getDataHoraRegisto(),
            resolveDataExpiracao(intencao),
            relacoes.size()
        );
        if (relacoes.isEmpty()) {
            throw new BusinessException("Intencao de pagamento sem cobrancas associadas: " + dto.getTransactionId());
        }

        if (ESTADO_PAGO.equalsIgnoreCase(intencao.getDmEstado())) {
            log.info(
                "Confirmar pagamento replay ignorado - intentionId: {}, transactionId: {}, estadoAtual: {}",
                intencao.getIntentionId(),
                dto.getTransactionId(),
                intencao.getDmEstado()
            );
            auditPagamentoCallback(intencao, dto, "PAYMENT_CALLBACK_REPLAY", "Callback de pagamento repetido", relacoes, 200);
            return new PagamentoConfirmacaoResult(intencao.getIntentionId(), findPagamentosConfirmados(relacoes));
        }
        if (isPagamentoIntencaoExpirada(intencao)) {
            log.warn(
                "Confirmar pagamento expirado antes da validacao - intentionId: {}, transactionId: {}, estadoAtual: {}, dataExpiracao: {}, now: {}",
                intencao.getIntentionId(),
                dto.getTransactionId(),
                intencao.getDmEstado(),
                resolveDataExpiracao(intencao),
                LocalDateTime.now()
            );
            updateIntencaoFromCallback(intencao, dto, ESTADO_EXPIRADO);
            auditPagamentoCallback(intencao, dto, "PAYMENT_CALLBACK_EXPIRED", "Callback recebido depois da expiracao da intencao", relacoes, 200);
            return new PagamentoConfirmacaoResult(intencao.getIntentionId(), Collections.emptyList());
        }
        boolean statusSuccess = isPagamentoGatewaySuccess(dto.getStatus());
        log.info(
            "Confirmar pagamento avaliacao status - intentionId: {}, transactionId: {}, status: [{}], statusLength: {}, statusSuccess: {}",
            intencao.getIntentionId(),
            dto.getTransactionId(),
            dto.getStatus(),
            dto.getStatus() == null ? null : dto.getStatus().length(),
            statusSuccess
        );
        if (!statusSuccess) {
            log.warn(
                "Confirmar pagamento falhou por status do gateway - intentionId: {}, transactionId: {}, status: [{}], channelCode: {}, errorDescription: {}",
                intencao.getIntentionId(),
                dto.getTransactionId(),
                dto.getStatus(),
                dto.getChannelCode(),
                dto.getMerchantRespErrorDescription()
            );
            updateIntencaoFromCallback(intencao, dto, ESTADO_FALHADO);
            auditPagamentoCallback(intencao, dto, "PAYMENT_CALLBACK_FAILED", "Pagamento recusado pelo gateway", relacoes, 200);
            return new PagamentoConfirmacaoResult(intencao.getIntentionId(), Collections.emptyList());
        }
        boolean gatewayValidated = paymentGatewayPaymentClient.validatePayment(dto);
        log.info(
            "Confirmar pagamento resultado validate gateway - intentionId: {}, transactionId: {}, validated: {}",
            intencao.getIntentionId(),
            dto.getTransactionId(),
            gatewayValidated
        );
        if (!gatewayValidated) {
            log.warn(
                "Confirmar pagamento falhou por validate gateway - intentionId: {}, transactionId: {}, status: [{}], channelCode: {}",
                intencao.getIntentionId(),
                dto.getTransactionId(),
                dto.getStatus(),
                dto.getChannelCode()
            );
            updateIntencaoFromCallback(intencao, dto, ESTADO_FALHADO);
            auditPagamentoCallback(intencao, dto, "PAYMENT_CALLBACK_INVALID", "Pagamento nao validado pelo gateway", relacoes, 200);
            return new PagamentoConfirmacaoResult(intencao.getIntentionId(), Collections.emptyList());
        }

        List<CobrancaPagamentoResponseDTO> pagamentos = new ArrayList<>();
        for (ZeeTPagamentoIntencaoCobrancaEntity relacao : relacoes) {
            ZeeTCobrancaEntity cobranca = cobrancaRepository.findById(relacao.getIdCobranca())
                .orElseThrow(() -> new BusinessException("Cobranca nao encontrada: " + relacao.getIdCobranca()));
            BigDecimal valorPagamento = resolveValorPagamentoCallback(relacao, cobranca);
            if (valorPagamento.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            CriarPagamentoRequestDTO pagamentoRequest = toPagamentoRequest(dto, cobranca, relacao.getIdPrestacao(), valorPagamento);
            List<ZeeTCobrancaTaxaEntity> cobrancaTaxas = cobrancaTaxaRepository.findByIdCobrancaOrderByIdAsc(cobranca.getId());
            CobrancaPagamentoResponseDTO pagamento = createPagamentoConfirmado(pagamentoRequest, cobranca, cobrancaTaxas);
            relacao.setIdPagamento(pagamento.getId());
            pagamentoIntencaoCobrancaRepository.save(relacao);
            pagamentos.add(pagamento);
        }

        updateIntencaoFromCallback(intencao, dto, ESTADO_PAGO);
        log.info(
            "Confirmar pagamento concluido com sucesso - intentionId: {}, transactionId: {}, pagamentosCriados: {}, novoEstado: {}",
            intencao.getIntentionId(),
            dto.getTransactionId(),
            pagamentos.size(),
            intencao.getDmEstado()
        );
        auditPagamentoCallback(intencao, dto, "PAYMENT_CALLBACK_SUCCESS", "Pagamento validado pelo gateway", relacoes, 201);
        return new PagamentoConfirmacaoResult(intencao.getIntentionId(), pagamentos);
    }

    private boolean isPagamentoGatewaySuccess(String status) {
        return PAYMENT_GATEWAY_STATUS_SUCCESS.equals(status)
            || PAYMENT_GATEWAY_STATUS_SUCCESS_LEGACY.equalsIgnoreCase(status);
    }

    private record PagamentoConfirmacaoResult(String intentionId, List<CobrancaPagamentoResponseDTO> pagamentos) {
    }

    @Override
    @Transactional(readOnly = true)
    public PagamentoIntencaoStatusResponseDTO consultarEstadoPagamento(String intentionId) {
        if (intentionId == null || intentionId.isBlank()) {
            throw new BusinessException("Informe o identificador da intencao de pagamento.");
        }

        ZeeTPagamentoIntencaoEntity intencao = pagamentoIntencaoRepository.findByIntentionId(intentionId)
            .orElseThrow(() -> new BusinessException("Intencao de pagamento nao encontrada: " + intentionId));
        List<ZeeTPagamentoIntencaoCobrancaEntity> relacoes = pagamentoIntencaoCobrancaRepository
            .findByIdIntencaoOrderByIdAsc(intencao.getId());
        String estadoResolvido = resolveEstadoIntencao(intencao);
        log.info(
            "Consultar status pagamento - intentionId: {}, transactionId: {}, estadoPersistido: {}, estadoResolvido: {}, dataExpiracao: {}, remainingSeconds: {}, relacoes: {}",
            intencao.getIntentionId(),
            intencao.getTransactionId(),
            intencao.getDmEstado(),
            estadoResolvido,
            resolveDataExpiracao(intencao),
            Math.max(0, Duration.between(LocalDateTime.now(), resolveDataExpiracao(intencao)).getSeconds()),
            relacoes.size()
        );

        return toPagamentoIntencaoStatusResponse(intencao, relacoes);
    }

    private ZeeTPagamentoIntencaoEntity savePagamentoIntencao(
        PaymentGatewayPaymentRequestDTO gatewayRequest,
        PaymentGatewayPaymentResponseDTO gatewayResponse,
        List<ZeeTCobrancaEntity> cobrancas,
        List<ZeeTCobrancaPrestacaoEntity> prestacoes
    ) {
        LocalDateTime dataHoraRegisto = LocalDateTime.now();
        ZeeTPagamentoIntencaoEntity intencao = new ZeeTPagamentoIntencaoEntity();
        intencao.setIntentionId(gatewayResponse.getIntentionId());
        intencao.setTransactionId(gatewayRequest.getTransactionId());
        intencao.setLinkPayment(gatewayResponse.getPaymentUrl());
        intencao.setValorTotal(gatewayRequest.getTotal());
        intencao.setDmEstado(ESTADO_PENDENTE);
        intencao.setChannelCode(gatewayRequest.getChannelCode());
        intencao.setUserRegisto(USER_PAYMENT_GATEWAY);
        intencao.setDataRegisto(java.time.LocalDate.now());
        intencao.setDataHoraRegisto(dataHoraRegisto);
        intencao.setDataExpiracao(dataHoraRegisto.plusMinutes(PAYMENT_GATEWAY_INTENTION_TIMEOUT_MINUTES));
        intencao = pagamentoIntencaoRepository.save(intencao);
        auditPagamentoIntencaoCriada(intencao, gatewayRequest, cobrancas);

        if (!prestacoes.isEmpty()) {
            for (ZeeTCobrancaPrestacaoEntity prestacao : prestacoes) {
                ZeeTPagamentoIntencaoCobrancaEntity relacao = new ZeeTPagamentoIntencaoCobrancaEntity();
                relacao.setIdIntencao(intencao.getId());
                relacao.setIdCobranca(prestacao.getIdCobranca());
                relacao.setIdPrestacao(prestacao.getId());
                relacao.setValorCobranca(calcularDividaPrestacao(prestacao));
                relacao = pagamentoIntencaoCobrancaRepository.save(relacao);
                auditPagamentoIntencaoCobrancaCriada(relacao, intencao);
            }
            return intencao;
        }

        for (ZeeTCobrancaEntity cobranca : cobrancas) {
            ZeeTPagamentoIntencaoCobrancaEntity relacao = new ZeeTPagamentoIntencaoCobrancaEntity();
            relacao.setIdIntencao(intencao.getId());
            relacao.setIdCobranca(cobranca.getId());
            relacao.setValorCobranca(calcularDividaAtual(cobranca));
            relacao = pagamentoIntencaoCobrancaRepository.save(relacao);
            auditPagamentoIntencaoCobrancaCriada(relacao, intencao);
        }
        return intencao;
    }

    private ZeeTPagamentoIntencaoEntity findPagamentoIntencao(String transactionId) {
        return pagamentoIntencaoRepository.findByIntentionId(transactionId)
            .or(() -> pagamentoIntencaoRepository.findByTransactionId(transactionId))
            .orElseThrow(() -> new BusinessException("Intencao de pagamento nao encontrada: " + transactionId));
    }

    private List<CobrancaPagamentoResponseDTO> findPagamentosConfirmados(List<ZeeTPagamentoIntencaoCobrancaEntity> relacoes) {
        List<ZeeTPagamentoEntity> pagamentos = pagamentoRepository.findAllById(relacoes.stream()
            .map(ZeeTPagamentoIntencaoCobrancaEntity::getIdPagamento)
            .filter(Objects::nonNull)
            .toList());
        List<ZeeTPagamentoTaxaEntity> pagamentoTaxas = findPagamentoTaxas(pagamentos);
        Map<Integer, List<ZeeTPagamentoTaxaEntity>> taxasPorPagamento = pagamentoTaxas.stream()
            .filter(pagamentoTaxa -> pagamentoTaxa.getIdPagamento() != null)
            .collect(Collectors.groupingBy(ZeeTPagamentoTaxaEntity::getIdPagamento));
        Map<Integer, ZeeTTaxaEntity> taxasPorId = findTaxas(Collections.emptyMap(), Collections.emptyList(), pagamentoTaxas);

        return pagamentos.stream()
            .map(pagamento -> toPagamentoResponse(
                pagamento,
                taxasPorPagamento.getOrDefault(pagamento.getId(), Collections.emptyList()),
                taxasPorId
            ))
            .toList();
    }

    private void validateGatewayCallback(PaymentGatewayPaymentValidationRequestDTO dto) {
        if (dto == null) {
            throw new BusinessException("Informe os dados de confirmacao do pagamento.");
        }
        if (dto.getTransactionId() == null || dto.getTransactionId().isBlank()) {
            throw new BusinessException("Campo obrigatorio do pagamento nao informado: transactionId");
        }
        if (dto.getChannelCode() == null || dto.getChannelCode().isBlank()) {
            throw new BusinessException("Campo obrigatorio do pagamento nao informado: channelCode");
        }
        if (!PAYMENT_GATEWAY_CHANNEL_CODE.equals(dto.getChannelCode())) {
            throw new BusinessException("Canal de pagamento invalido: " + dto.getChannelCode());
        }
    }

    private void normalizeGatewayCallback(PaymentGatewayPaymentValidationRequestDTO dto) {
        if (dto == null) {
            return;
        }
        dto.setTransactionId(normalizeCallbackText(dto.getTransactionId()));
        dto.setStatus(normalizeCallbackText(dto.getStatus()));
        dto.setChannelCode(normalizeCallbackText(dto.getChannelCode()));
        dto.setMerchantRespMerchantRef(normalizeCallbackText(dto.getMerchantRespMerchantRef()));
        dto.setMerchantRespMerchantSession(normalizeCallbackText(dto.getMerchantRespMerchantSession()));
        dto.setFingerprint(normalizeFingerprint(dto.getFingerprint()));
    }

    private String normalizeCallbackText(String value) {
        return value == null ? null : value.trim();
    }

    private String normalizeFingerprint(String fingerprint) {
        if (fingerprint == null) {
            return null;
        }
        String normalized = fingerprint.trim();
        if (normalized.contains(" ") && !normalized.contains("+")) {
            normalized = normalized.replace(' ', '+');
            log.info("Confirmar pagamento fingerprint normalizado - espacos convertidos para '+'.");
        }
        return normalized;
    }

    private void updateIntencaoFromCallback(
        ZeeTPagamentoIntencaoEntity intencao,
        PaymentGatewayPaymentValidationRequestDTO dto,
        String estado
    ) {
        intencao.setDmEstado(estado);
        intencao.setChannelCode(dto.getChannelCode());
        intencao.setMerchantRespErrorDescription(dto.getMerchantRespErrorDescription());
        intencao.setMerchantRespMerchantRef(dto.getMerchantRespMerchantRef());
        intencao.setMerchantRespMerchantSession(dto.getMerchantRespMerchantSession());
        intencao.setFingerprint(dto.getFingerprint());
        intencao.setDataPagamento(java.time.LocalDate.now());
        pagamentoIntencaoRepository.save(intencao);
    }

    private PagamentoIntencaoStatusResponseDTO toPagamentoIntencaoStatusResponse(
        ZeeTPagamentoIntencaoEntity intencao,
        List<ZeeTPagamentoIntencaoCobrancaEntity> relacoes
    ) {
        String estado = resolveEstadoIntencao(intencao);
        LocalDateTime dataExpiracao = resolveDataExpiracao(intencao);
        long remainingSeconds = Math.max(0, Duration.between(LocalDateTime.now(), dataExpiracao).getSeconds());

        PagamentoIntencaoStatusResponseDTO response = new PagamentoIntencaoStatusResponseDTO();
        response.setIntentionId(intencao.getIntentionId());
        response.setTransactionId(intencao.getTransactionId());
        response.setEstado(estado);
        response.setFinalizado(isEstadoFinalizado(estado));
        response.setPago(ESTADO_PAGO.equalsIgnoreCase(estado));
        response.setExpirado(ESTADO_EXPIRADO.equalsIgnoreCase(estado));
        response.setLinkPayment(intencao.getLinkPayment());
        response.setValorTotal(intencao.getValorTotal());
        response.setCreatedAt(resolveDataHoraRegisto(intencao));
        response.setExpiresAt(dataExpiracao);
        response.setRemainingSeconds(remainingSeconds);
        response.setIdsCobranca(relacoes.stream()
            .map(ZeeTPagamentoIntencaoCobrancaEntity::getIdCobranca)
            .filter(Objects::nonNull)
            .distinct()
            .toList());
        response.setIdsPrestacao(relacoes.stream()
            .map(ZeeTPagamentoIntencaoCobrancaEntity::getIdPrestacao)
            .filter(Objects::nonNull)
            .distinct()
            .toList());
        response.setIdsPagamento(relacoes.stream()
            .map(ZeeTPagamentoIntencaoCobrancaEntity::getIdPagamento)
            .filter(Objects::nonNull)
            .toList());
        return response;
    }

    private String resolveEstadoIntencao(ZeeTPagamentoIntencaoEntity intencao) {
        if (ESTADO_PENDENTE.equalsIgnoreCase(intencao.getDmEstado()) && isPagamentoIntencaoExpirada(intencao)) {
            return ESTADO_EXPIRADO;
        }
        return intencao.getDmEstado();
    }

    private boolean isPagamentoIntencaoExpirada(ZeeTPagamentoIntencaoEntity intencao) {
        return ESTADO_PENDENTE.equalsIgnoreCase(intencao.getDmEstado())
            && !LocalDateTime.now().isBefore(resolveDataExpiracao(intencao));
    }

    private boolean isEstadoFinalizado(String estado) {
        return ESTADO_PAGO.equalsIgnoreCase(estado)
            || ESTADO_FALHADO.equalsIgnoreCase(estado)
            || ESTADO_EXPIRADO.equalsIgnoreCase(estado);
    }

    private LocalDateTime resolveDataHoraRegisto(ZeeTPagamentoIntencaoEntity intencao) {
        if (intencao.getDataHoraRegisto() != null) {
            return intencao.getDataHoraRegisto();
        }
        if (intencao.getDataRegisto() != null) {
            return intencao.getDataRegisto().atStartOfDay();
        }
        return LocalDateTime.now();
    }

    private LocalDateTime resolveDataExpiracao(ZeeTPagamentoIntencaoEntity intencao) {
        if (intencao.getDataExpiracao() != null) {
            return intencao.getDataExpiracao();
        }
        return resolveDataHoraRegisto(intencao).plusMinutes(PAYMENT_GATEWAY_INTENTION_TIMEOUT_MINUTES);
    }

    private BigDecimal resolveValorPagamentoCallback(
        ZeeTPagamentoIntencaoCobrancaEntity relacao,
        ZeeTCobrancaEntity cobranca
    ) {
        if (relacao.getIdPrestacao() != null) {
            ZeeTCobrancaPrestacaoEntity prestacao = findPrestacaoForPagamento(cobranca.getId(), relacao.getIdPrestacao());
            BigDecimal dividaPrestacao = calcularDividaPrestacao(prestacao);
            if (dividaPrestacao.compareTo(BigDecimal.ZERO) <= 0) {
                return BigDecimal.ZERO;
            }
            BigDecimal valorIntencao = relacao.getValorCobranca() != null ? relacao.getValorCobranca() : dividaPrestacao;
            return valorIntencao.min(dividaPrestacao);
        }
        BigDecimal dividaAtual = calcularDividaAtual(cobranca);
        if (dividaAtual.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal valorIntencao = relacao.getValorCobranca() != null ? relacao.getValorCobranca() : dividaAtual;
        return valorIntencao.min(dividaAtual);
    }

    private CriarPagamentoRequestDTO toPagamentoRequest(
        PaymentGatewayPaymentValidationRequestDTO dto,
        ZeeTCobrancaEntity cobranca,
        Integer idPrestacao,
        BigDecimal valorPagamento
    ) {
        CriarPagamentoRequestDTO request = new CriarPagamentoRequestDTO();
        request.setIdCobranca(cobranca.getId());
        request.setIdPrestacao(idPrestacao);
        request.setValor(valorPagamento);
        request.setIntentionId(dto.getTransactionId());
        request.setEntidade(dto.getChannelCode());
        request.setReferencia(firstText(dto.getMerchantRespMerchantRef(), dto.getMerchantRespMerchantSession(), dto.getTransactionId()));
        request.setSessao(dto.getMerchantRespMerchantSession());
        request.setUser(USER_PAYMENT_GATEWAY);
        return request;
    }

    private CobrancaPagamentoResponseDTO createPagamentoConfirmado(
        CriarPagamentoRequestDTO dto,
        ZeeTCobrancaEntity cobranca,
        List<ZeeTCobrancaTaxaEntity> cobrancaTaxas
    ) {
        validateValorPagamento(dto.getValor(), cobranca, dto.getIdPrestacao());
        ZeeTSolicitacaoTaxaEntity solicTaxa = findSolicTaxa(cobranca.getIdSolicTaxa());
        ZeeTPagamentoEntity pagamento = buildPagamento(dto, cobranca, solicTaxa, cobrancaTaxas);
        pagamento = pagamentoRepository.save(pagamento);

        List<ZeeTPagamentoTaxaEntity> pagamentoTaxas = createPagamentoTaxas(pagamento, cobrancaTaxas, dto);
        atualizarCobrancaAposPagamento(cobranca, cobrancaTaxas);
        atualizarPrestacaoAposPagamento(dto.getIdPrestacao(), pagamento.getId());
        auditPagamentoCriado(pagamento, dto);

        Map<Integer, ZeeTTaxaEntity> taxasPorId = findTaxas(Collections.emptyMap(), Collections.emptyList(), pagamentoTaxas);
        return toPagamentoResponse(pagamento, pagamentoTaxas, taxasPorId);
    }

    private void validateValorPagamento(BigDecimal valor, ZeeTCobrancaEntity cobranca, Integer idPrestacao) {
        if (valor == null || valor.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("O valor do pagamento deve ser maior que zero.");
        }
        BigDecimal dividaAtual = idPrestacao == null
            ? calcularDividaAtual(cobranca)
            : calcularDividaPrestacao(findPrestacaoForPagamento(cobranca.getId(), idPrestacao))
                .min(calcularDividaAtual(cobranca));
        if (valor.compareTo(dividaAtual) > 0) {
            throw new BusinessException("O valor do pagamento nao pode ser superior a divida atual.");
        }
    }

    private List<Integer> normalizeIdsCobranca(List<Integer> idsCobranca) {
        if (idsCobranca == null || idsCobranca.isEmpty()) {
            throw new BusinessException("Informe ao menos uma cobranca para pagamento.");
        }
        return idsCobranca.stream()
            .filter(Objects::nonNull)
            .collect(Collectors.collectingAndThen(
                Collectors.toCollection(LinkedHashSet::new),
                ArrayList::new
            ));
    }

    private List<Integer> normalizeIdsPrestacao(List<Integer> idsPrestacao) {
        if (idsPrestacao == null || idsPrestacao.isEmpty()) {
            return Collections.emptyList();
        }
        return idsPrestacao.stream()
            .filter(Objects::nonNull)
            .collect(Collectors.collectingAndThen(
                Collectors.toCollection(LinkedHashSet::new),
                ArrayList::new
            ));
    }

    private List<ZeeTCobrancaEntity> findCobrancasForPagamento(List<Integer> idsCobranca) {
        if (idsCobranca.isEmpty()) {
            throw new BusinessException("Informe ao menos uma cobranca para pagamento.");
        }

        Map<Integer, ZeeTCobrancaEntity> cobrancasPorId = cobrancaRepository.findAllForPagamento(idsCobranca).stream()
            .collect(Collectors.toMap(ZeeTCobrancaEntity::getId, Function.identity()));

        List<Integer> idsNaoEncontrados = idsCobranca.stream()
            .filter(id -> !cobrancasPorId.containsKey(id))
            .toList();
        if (!idsNaoEncontrados.isEmpty()) {
            throw new BusinessException("Cobranca nao encontrada: " + idsNaoEncontrados);
        }

        return idsCobranca.stream()
            .map(cobrancasPorId::get)
            .toList();
    }

    private List<ZeeTCobrancaPrestacaoEntity> findPrestacoesForPagamento(List<Integer> idsCobranca, List<Integer> idsPrestacao) {
        if (idsPrestacao.isEmpty()) {
            return Collections.emptyList();
        }

        Map<Integer, ZeeTCobrancaPrestacaoEntity> prestacoesPorId = prestacaoRepository.findAllById(idsPrestacao).stream()
            .collect(Collectors.toMap(ZeeTCobrancaPrestacaoEntity::getId, Function.identity()));
        List<Integer> idsNaoEncontrados = idsPrestacao.stream()
            .filter(id -> !prestacoesPorId.containsKey(id))
            .toList();
        if (!idsNaoEncontrados.isEmpty()) {
            throw new BusinessException("Prestacao nao encontrada: " + idsNaoEncontrados);
        }

        Set<Integer> idsCobrancaSet = new LinkedHashSet<>(idsCobranca);
        List<Integer> idsPrestacaoInvalidos = idsPrestacao.stream()
            .map(prestacoesPorId::get)
            .filter(prestacao -> !idsCobrancaSet.contains(prestacao.getIdCobranca()))
            .map(ZeeTCobrancaPrestacaoEntity::getId)
            .toList();
        if (!idsPrestacaoInvalidos.isEmpty()) {
            throw new BusinessException("Prestacao nao pertence as cobrancas informadas: " + idsPrestacaoInvalidos);
        }

        return idsPrestacao.stream()
            .map(prestacoesPorId::get)
            .toList();
    }

    private ZeeTCobrancaPrestacaoEntity findPrestacaoForPagamento(Integer idCobranca, Integer idPrestacao) {
        ZeeTCobrancaPrestacaoEntity prestacao = prestacaoRepository.findById(idPrestacao)
            .orElseThrow(() -> new BusinessException("Prestacao nao encontrada: " + idPrestacao));
        if (!Objects.equals(prestacao.getIdCobranca(), idCobranca)) {
            throw new BusinessException("Prestacao nao pertence a cobranca informada: " + idPrestacao);
        }
        return prestacao;
    }

    private BigDecimal calcularValorTotalDivida(List<ZeeTCobrancaEntity> cobrancas) {
        return cobrancas.stream()
            .map(this::calcularDividaAtual)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal calcularValorTotalPrestacoes(List<ZeeTCobrancaPrestacaoEntity> prestacoes) {
        return prestacoes.stream()
            .map(this::calcularDividaPrestacao)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private PaymentGatewayPaymentRequestDTO toPaymentGatewayRequest(
        List<Integer> idsCobranca,
        BigDecimal valorTotalPagamento
    ) {
        PaymentGatewayPaymentRequestDTO request = new PaymentGatewayPaymentRequestDTO();
        request.setChannelCode(PAYMENT_GATEWAY_CHANNEL_CODE);
        request.setTransactionId(buildPaymentTransactionId(idsCobranca));
        request.setTotal(valorTotalPagamento);
        request.setPaymentType(PAYMENT_GATEWAY_PAYMENT_TYPE);
        request.setEmail(PAYMENT_GATEWAY_EMAIL);
        request.setBillAddrCountry(PAYMENT_GATEWAY_BILL_ADDR_COUNTRY);
        request.setBillAddrCity(PAYMENT_GATEWAY_BILL_ADDR_CITY);
        request.setBillAddrLine1(PAYMENT_GATEWAY_BILL_ADDR_LINE1);
        request.setBillAddrPostCode(PAYMENT_GATEWAY_BILL_ADDR_POST_CODE);
        return request;
    }

    private String buildPaymentTransactionId(List<Integer> idsCobranca) {
        return "COB" + idsCobranca.get(0) + "L" + idsCobranca.size() + System.currentTimeMillis();
    }

    private ZeeTPagamentoEntity buildPagamento(
        CriarPagamentoRequestDTO dto,
        ZeeTCobrancaEntity cobranca,
        ZeeTSolicitacaoTaxaEntity solicTaxa,
        List<ZeeTCobrancaTaxaEntity> cobrancaTaxas
    ) {
        ZeeTPagamentoEntity pagamento = new ZeeTPagamentoEntity();
        pagamento.setIdSolicitacao(cobranca.getIdSolicitacao());
        pagamento.setIdCobranca(cobranca.getId());
        pagamento.setIdPrestacao(dto.getIdPrestacao());
        pagamento.setIdSolicTaxa(cobranca.getIdSolicTaxa());
        pagamento.setIdTpSolicTaxa(solicTaxa != null ? solicTaxa.getIdTpSolicTaxa() : null);
        pagamento.setIdInvestidor(cobranca.getIdInvestidor());
        pagamento.setIdPromotor(solicTaxa != null ? solicTaxa.getIdPromotor() : null);
        pagamento.setIdProjeto(cobranca.getIdProjeto());
        pagamento.setIdProcesso(cobranca.getNrProcesso());
        pagamento.setNrProcesso(cobranca.getNrProcesso() != null ? cobranca.getNrProcesso().toString() : null);
        pagamento.setValor(dto.getValor());
        pagamento.setValorPago(dto.getValor().toPlainString());
        pagamento.setDataPagamento(java.time.LocalDate.now());
        pagamento.setDataRegisto(java.time.LocalDate.now());
        pagamento.setUserRegisto(firstText(dto.getUser(), "system"));
        pagamento.setUserPagamento(firstText(dto.getUser(), "system"));
        pagamento.setDmEstadoPag(ESTADO_PAGO);
        pagamento.setDmEstado(ESTADO_ATIVO);
        pagamento.setEntidade(dto.getEntidade());
        pagamento.setReferencia(dto.getReferencia());
        pagamento.setSessao(dto.getSessao());
        pagamento.setFormaPagamento(FORMA_PAGAMENTO_VINT4);
        pagamento.setOrigemPagamento(ORIGEM_PAGAMENTO_PORTAL);
        pagamento.setFlagIntegracao(FLAG_INTEGRACAO_TRUE);
        pagamento.setDataIntegracao(java.time.LocalDate.now());
        pagamento.setUserIntegracao(firstText(dto.getUser(), "system"));
        pagamento.setIdTaxa(resolvePagamentoIdTaxa(cobrancaTaxas));
        return pagamento;
    }

    private List<ZeeTPagamentoTaxaEntity> createPagamentoTaxas(
        ZeeTPagamentoEntity pagamento,
        List<ZeeTCobrancaTaxaEntity> cobrancaTaxas,
        CriarPagamentoRequestDTO dto
    ) {
        BigDecimal totalTaxas = cobrancaTaxas.stream()
            .map(ZeeTCobrancaTaxaEntity::getValor)
            .filter(Objects::nonNull)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalAlocado = BigDecimal.ZERO;
        List<ZeeTPagamentoTaxaEntity> pagamentoTaxas = new ArrayList<>();
        for (int i = 0; i < cobrancaTaxas.size(); i++) {
            ZeeTCobrancaTaxaEntity cobrancaTaxa = cobrancaTaxas.get(i);
            BigDecimal valorTaxa = resolveValorPagamentoTaxa(dto.getValor(), cobrancaTaxa, totalTaxas, totalAlocado, i == cobrancaTaxas.size() - 1);
            totalAlocado = totalAlocado.add(valorTaxa);
            ZeeTPagamentoTaxaEntity pagamentoTaxa = new ZeeTPagamentoTaxaEntity();
            pagamentoTaxa.setIdPagamento(pagamento.getId());
            pagamentoTaxa.setIdTaxa(cobrancaTaxa.getIdTaxa());
            pagamentoTaxa.setIdTaxaCond(cobrancaTaxa.getIdTaxaCond());
            pagamentoTaxa.setValor(valorTaxa);
            pagamentoTaxa.setDmEstado(ESTADO_PAGO);
            pagamentoTaxa.setUserRegisto(firstText(dto.getUser(), "system"));
            pagamentoTaxa.setDataRegisto(java.time.LocalDate.now());
            pagamentoTaxas.add(pagamentoTaxaRepository.save(pagamentoTaxa));
        }
        return pagamentoTaxas;
    }

    private BigDecimal resolveValorPagamentoTaxa(
        BigDecimal valorPagamento,
        ZeeTCobrancaTaxaEntity cobrancaTaxa,
        BigDecimal totalTaxas,
        BigDecimal totalAlocado,
        boolean ultimaTaxa
    ) {
        if (ultimaTaxa) {
            return valorPagamento.subtract(totalAlocado);
        }
        if (totalTaxas.compareTo(BigDecimal.ZERO) == 0 || cobrancaTaxa.getValor() == null) {
            return BigDecimal.ZERO;
        }
        return valorPagamento
            .multiply(cobrancaTaxa.getValor())
            .divide(totalTaxas, 2, RoundingMode.HALF_UP);
    }

    private void atualizarCobrancaAposPagamento(
        ZeeTCobrancaEntity cobranca,
        List<ZeeTCobrancaTaxaEntity> cobrancaTaxas
    ) {
        BigDecimal total = parseMoney(cobranca.getValorTotal());
        BigDecimal pagoAtual = calcularTotalPago(cobranca.getId());
        BigDecimal divida = total.subtract(pagoAtual).max(BigDecimal.ZERO);
        boolean pago = divida.compareTo(BigDecimal.ZERO) == 0;

        cobranca.setValorPago(pagoAtual.toPlainString());
        cobranca.setValorDivida(divida.toPlainString());
        cobranca.setDmEstado(pago ? ESTADO_PAGO : ESTADO_PENDENTE);
        cobrancaRepository.save(cobranca);

        if (pago && !cobrancaTaxas.isEmpty()) {
            cobrancaTaxas.forEach(cobrancaTaxa -> cobrancaTaxa.setDmEstado(ESTADO_PAGO));
            cobrancaTaxaRepository.saveAll(cobrancaTaxas);
        }
    }

    private void atualizarPrestacaoAposPagamento(Integer idPrestacao, Integer idPagamento) {
        if (idPrestacao == null) {
            return;
        }
        ZeeTCobrancaPrestacaoEntity prestacao = prestacaoRepository.findById(idPrestacao)
            .orElseThrow(() -> new BusinessException("Prestacao nao encontrada: " + idPrestacao));
        BigDecimal divida = calcularDividaPrestacao(prestacao);
        prestacao.setIdPagamento(idPagamento);
        prestacao.setDmEstado(divida.compareTo(BigDecimal.ZERO) == 0 ? ESTADO_PAGO : ESTADO_PENDENTE);
        prestacaoRepository.save(prestacao);
    }

    private BigDecimal calcularDividaAtual(ZeeTCobrancaEntity cobranca) {
        BigDecimal total = parseMoney(cobranca.getValorTotal());
        return total.subtract(calcularTotalPago(cobranca.getId())).max(BigDecimal.ZERO);
    }

    private BigDecimal calcularDividaPrestacao(ZeeTCobrancaPrestacaoEntity prestacao) {
        BigDecimal total = parseMoney(prestacao.getValor());
        return total.subtract(calcularTotalPagoPrestacao(prestacao.getId())).max(BigDecimal.ZERO);
    }

    private BigDecimal calcularTotalPago(Integer idCobranca) {
        return pagamentoRepository.findByIdCobrancaInOrderByIdCobrancaAscDataPagamentoDescIdDesc(List.of(idCobranca))
            .stream()
            .map(this::resolveValorPago)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private boolean temComprovativoEmAnalise(ZeeTPagamentoEntity pagamento) {
        return ESTADO_PENDENTE.equalsIgnoreCase(pagamento.getDmEstadoPag())
            && org.springframework.util.StringUtils.hasText(pagamento.getPathComprovativoPagamento());
    }

    private boolean emAnalise(List<ZeeTPagamentoEntity> pagamentos, Integer idPrestacao) {
        return pagamentos.stream()
            .filter(this::temComprovativoEmAnalise)
            .anyMatch(pagamento -> idPrestacao == null || pagamento.getIdPrestacao() == null
                || Objects.equals(idPrestacao, pagamento.getIdPrestacao()));
    }

    private void validarSemComprovativoEmAnalise(Integer idCobranca, Integer idPrestacao) {
        List<ZeeTCobrancaPrestacaoEntity> prestacoes = prestacaoRepository
            .findByIdCobrancaInOrderByIdCobrancaAscIdAsc(List.of(idCobranca));
        if (emAnalise(findPagamentos(List.of(idCobranca), prestacoes), idPrestacao)) {
            throw new BusinessException(MOTIVO_EM_ANALISE);
        }
    }

    private BigDecimal calcularTotalPagoPrestacao(Integer idPrestacao) {
        return pagamentoRepository.findByIdPrestacaoInOrderByIdPrestacaoAscDataPagamentoDescIdDesc(List.of(idPrestacao))
            .stream()
            .map(this::resolveValorPago)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private ZeeTSolicitacaoTaxaEntity findSolicTaxa(Integer idSolicTaxa) {
        if (idSolicTaxa == null) {
            return null;
        }
        return solicitacaoTaxaRepository.findById(idSolicTaxa).orElse(null);
    }

    private BigDecimal resolveValorPago(ZeeTPagamentoEntity pagamento) {
        if (!ESTADO_PAGO.equalsIgnoreCase(pagamento.getDmEstadoPag())) {
            return BigDecimal.ZERO;
        }
        if (pagamento.getValorPago() != null && !pagamento.getValorPago().isBlank()) {
            return parseMoney(pagamento.getValorPago());
        }
        return pagamento.getValor() != null ? pagamento.getValor() : BigDecimal.ZERO;
    }

    private BigDecimal parseMoney(String value) {
        if (value == null || value.isBlank()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(value.trim().replace(",", "."));
        } catch (NumberFormatException ex) {
            throw new BusinessException("Valor monetario invalido: " + value);
        }
    }

    private BigDecimal resolvePagamentoIdTaxa(List<ZeeTCobrancaTaxaEntity> cobrancaTaxas) {
        if (cobrancaTaxas.size() != 1 || cobrancaTaxas.get(0).getIdTaxa() == null) {
            return null;
        }
        return BigDecimal.valueOf(cobrancaTaxas.get(0).getIdTaxa());
    }

    private void auditPagamentoCriado(ZeeTPagamentoEntity pagamento, CriarPagamentoRequestDTO dto) {
        changeLogsService.createLogsAsyncSafe(
            List.of(
                logItem("id_cobranca", null, pagamento.getIdCobranca()),
                logItem("valor", null, pagamento.getValor()),
                logItem("referencia", null, pagamento.getReferencia()),
                logItem("sessao", null, pagamento.getSessao()),
                logItem("duc", null, pagamento.getDuc())
            ),
            "CREATE",
            "zee_t_pagamento",
            String.valueOf(pagamento.getId()),
            "Pagamento registado",
            AuditContext.builder()
                .userId(dto.getUser())
                .userEmail(dto.getUser())
                .build()
        );
        runAfterCommit(() -> transactionAuditService.createAsyncSafe(transactionAuditPagamentoCriado(pagamento, dto)));
    }

    private TransactionAuditRequestDTO transactionAuditPagamentoCriado(ZeeTPagamentoEntity pagamento, CriarPagamentoRequestDTO dto) {
        TransactionAuditRequestDTO audit = new TransactionAuditRequestDTO();
        audit.setUserId(dto.getUser());
        audit.setActionType("PAYMENT");
        audit.setActionLabel("Pagamento");
        audit.setDescription("Pagamento registado #" + pagamento.getId());
        audit.setTableName("zee_t_pagamento");
        audit.setTableId(String.valueOf(pagamento.getId()));
        audit.setModule("PAGAMENTO");
        audit.setRequestMethod("POST");
        audit.setRequestUri("/api/v1/pagamentos");
        audit.setStatusCode(201);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("idCobranca", pagamento.getIdCobranca());
        metadata.put("idInvestidor", pagamento.getIdInvestidor());
        metadata.put("idProjeto", pagamento.getIdProjeto());
        metadata.put("idSolicitacao", pagamento.getIdSolicitacao());
        metadata.put("valor", pagamento.getValor());
        metadata.put("source", "business_service");
        audit.setMetadata(metadata);
        return audit;
    }

    private void auditPagamentoIntencaoCriada(
        ZeeTPagamentoIntencaoEntity intencao,
        PaymentGatewayPaymentRequestDTO gatewayRequest,
        List<ZeeTCobrancaEntity> cobrancas
    ) {
        List<Integer> idsCobranca = cobrancas.stream().map(ZeeTCobrancaEntity::getId).toList();
        changeLogsService.createLogsAsyncSafe(
            List.of(
                logItem("intention_id", null, intencao.getIntentionId()),
                logItem("transaction_id", null, intencao.getTransactionId()),
                logItem("valor_total", null, intencao.getValorTotal()),
                logItem("dm_estado", null, intencao.getDmEstado()),
                logItem("ids_cobranca", null, idsCobranca)
            ),
            "CREATE",
            "zee_t_pagamento_intencao",
            String.valueOf(intencao.getId()),
            "Intencao de pagamento criada",
            AuditContext.builder()
                .userId(USER_PAYMENT_GATEWAY)
                .userEmail(USER_PAYMENT_GATEWAY)
                .build()
        );
        runAfterCommit(() -> transactionAuditService.createAsyncSafe(
            transactionAuditPagamentoIntencaoCriada(intencao, gatewayRequest, idsCobranca)
        ));
    }

    private TransactionAuditRequestDTO transactionAuditPagamentoIntencaoCriada(
        ZeeTPagamentoIntencaoEntity intencao,
        PaymentGatewayPaymentRequestDTO gatewayRequest,
        List<Integer> idsCobranca
    ) {
        TransactionAuditRequestDTO audit = new TransactionAuditRequestDTO();
        audit.setUserId(USER_PAYMENT_GATEWAY);
        audit.setActionType("PAYMENT_INTENTION_CREATE");
        audit.setActionLabel("Criacao de intencao de pagamento");
        audit.setDescription("Intencao de pagamento criada #" + intencao.getId());
        audit.setTableName("zee_t_pagamento_intencao");
        audit.setTableId(String.valueOf(intencao.getId()));
        audit.setModule("PAGAMENTO");
        audit.setRequestMethod("POST");
        audit.setRequestUri("/api/v1/pagamentos/realizar-pagamento");
        audit.setStatusCode(201);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("intentionId", intencao.getIntentionId());
        metadata.put("transactionId", intencao.getTransactionId());
        metadata.put("idsCobranca", idsCobranca);
        metadata.put("valorTotal", intencao.getValorTotal());
        metadata.put("channelCode", gatewayRequest.getChannelCode());
        metadata.put("paymentType", gatewayRequest.getPaymentType());
        metadata.put("source", "payment_gateway");
        audit.setMetadata(metadata);
        return audit;
    }

    private void auditPagamentoIntencaoCobrancaCriada(
        ZeeTPagamentoIntencaoCobrancaEntity relacao,
        ZeeTPagamentoIntencaoEntity intencao
    ) {
        changeLogsService.createLogsAsyncSafe(
            List.of(
                logItem("id_intencao", null, relacao.getIdIntencao()),
                logItem("id_cobranca", null, relacao.getIdCobranca()),
                logItem("id_prestacao", null, relacao.getIdPrestacao()),
                logItem("valor_cobranca", null, relacao.getValorCobranca())
            ),
            "CREATE",
            "zee_t_pagamento_intencao_cobranca",
            String.valueOf(relacao.getId()),
            "Cobranca associada a intencao de pagamento",
            AuditContext.builder()
                .userId(USER_PAYMENT_GATEWAY)
                .userEmail(USER_PAYMENT_GATEWAY)
                .build()
        );
        runAfterCommit(() -> transactionAuditService.createAsyncSafe(
            transactionAuditPagamentoIntencaoCobrancaCriada(relacao, intencao)
        ));
    }

    private TransactionAuditRequestDTO transactionAuditPagamentoIntencaoCobrancaCriada(
        ZeeTPagamentoIntencaoCobrancaEntity relacao,
        ZeeTPagamentoIntencaoEntity intencao
    ) {
        TransactionAuditRequestDTO audit = new TransactionAuditRequestDTO();
        audit.setUserId(USER_PAYMENT_GATEWAY);
        audit.setActionType("PAYMENT_INTENTION_LINK_CREATE");
        audit.setActionLabel("Associacao de cobranca a intencao");
        audit.setDescription("Cobranca #" + relacao.getIdCobranca() + " associada a intencao #" + relacao.getIdIntencao());
        audit.setTableName("zee_t_pagamento_intencao_cobranca");
        audit.setTableId(String.valueOf(relacao.getId()));
        audit.setModule("PAGAMENTO");
        audit.setRequestMethod("POST");
        audit.setRequestUri("/api/v1/pagamentos/realizar-pagamento");
        audit.setStatusCode(201);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("idIntencao", relacao.getIdIntencao());
        metadata.put("idCobranca", relacao.getIdCobranca());
        metadata.put("idPrestacao", relacao.getIdPrestacao());
        metadata.put("intentionId", intencao.getIntentionId());
        metadata.put("transactionId", intencao.getTransactionId());
        metadata.put("valorCobranca", relacao.getValorCobranca());
        metadata.put("source", "payment_gateway");
        audit.setMetadata(metadata);
        return audit;
    }

    private void auditPagamentoCallback(
        ZeeTPagamentoIntencaoEntity intencao,
        PaymentGatewayPaymentValidationRequestDTO dto,
        String actionType,
        String description,
        List<ZeeTPagamentoIntencaoCobrancaEntity> relacoes,
        int statusCode
    ) {
        changeLogsService.createLogsAsyncSafe(
            List.of(
                logItem("dm_estado", null, intencao.getDmEstado()),
                logItem("channel_code", null, dto.getChannelCode()),
                logItem("merchant_resp_error_description", null, dto.getMerchantRespErrorDescription()),
                logItem("merchant_resp_merchant_ref", null, dto.getMerchantRespMerchantRef()),
                logItem("merchant_resp_merchant_session", null, dto.getMerchantRespMerchantSession()),
                logItem("fingerprint_present", null, dto.getFingerprint() != null && !dto.getFingerprint().isBlank())
            ),
            "UPDATE",
            "zee_t_pagamento_intencao",
            String.valueOf(intencao.getId()),
            description,
            AuditContext.builder()
                .userId(USER_PAYMENT_GATEWAY)
                .userEmail(USER_PAYMENT_GATEWAY)
                .build()
        );
        runAfterCommit(() -> transactionAuditService.createAsyncSafe(
            transactionAuditPagamentoCallback(intencao, dto, actionType, description, relacoes, statusCode)
        ));
    }

    private TransactionAuditRequestDTO transactionAuditPagamentoCallback(
        ZeeTPagamentoIntencaoEntity intencao,
        PaymentGatewayPaymentValidationRequestDTO dto,
        String actionType,
        String description,
        List<ZeeTPagamentoIntencaoCobrancaEntity> relacoes,
        int statusCode
    ) {
        TransactionAuditRequestDTO audit = new TransactionAuditRequestDTO();
        audit.setUserId(USER_PAYMENT_GATEWAY);
        audit.setActionType(actionType);
        audit.setActionLabel("Callback de pagamento");
        audit.setDescription(description + " #" + intencao.getId());
        audit.setTableName("zee_t_pagamento_intencao");
        audit.setTableId(String.valueOf(intencao.getId()));
        audit.setModule("PAGAMENTO");
        audit.setRequestMethod("POST");
        audit.setRequestUri("/api/v1/pagamentos");
        audit.setStatusCode(statusCode);

        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("intentionId", intencao.getIntentionId());
        metadata.put("transactionId", dto.getTransactionId());
        metadata.put("status", dto.getStatus());
        metadata.put("estado", intencao.getDmEstado());
        metadata.put("channelCode", dto.getChannelCode());
        metadata.put("merchantRespMerchantRef", dto.getMerchantRespMerchantRef());
        metadata.put("merchantRespMerchantSession", dto.getMerchantRespMerchantSession());
        metadata.put("fingerprintPresent", dto.getFingerprint() != null && !dto.getFingerprint().isBlank());
        metadata.put("idsCobranca", relacoes.stream().map(ZeeTPagamentoIntencaoCobrancaEntity::getIdCobranca).toList());
        metadata.put("idsPagamento", relacoes.stream().map(ZeeTPagamentoIntencaoCobrancaEntity::getIdPagamento).filter(Objects::nonNull).toList());
        metadata.put("source", "payment_gateway_callback");
        audit.setMetadata(metadata);
        return audit;
    }

    private ChangeLogsItem logItem(String column, Object oldValue, Object newValue) {
        ChangeLogsItem item = new ChangeLogsItem();
        item.setColumn(column);
        item.setOldValue(oldValue);
        item.setNewValue(newValue);
        return item;
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
            return;
        }
        action.run();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CobrancaInvestidorResponseDTO> findByInvestidorId(Integer idInvestidor) {
        if (idInvestidor == null) {
            throw new BusinessException("Informe o id do investidor.");
        }
        if (!investidorRepository.existsById(idInvestidor)) {
            throw new BusinessException("Investidor nao encontrado: " + idInvestidor);
        }

        List<ZeeTCobrancaEntity> cobrancas = cobrancaRepository.findByIdInvestidorOrderByDataEmissaoDescIdDesc(idInvestidor);
        if (cobrancas.isEmpty()) {
            return Collections.emptyList();
        }

        List<Integer> idsCobranca = cobrancas.stream().map(ZeeTCobrancaEntity::getId).toList();
        List<ZeeTCobrancaPrestacaoEntity> prestacoes = prestacaoRepository.findByIdCobrancaInOrderByIdCobrancaAscIdAsc(idsCobranca);
        List<ZeeTPagamentoEntity> pagamentos = findPagamentos(idsCobranca, prestacoes);
        List<ZeeTSolicitacaoCobrancaEntity> relacoes = solicitacaoCobrancaRepository.findByIdCobrancaIn(idsCobranca);
        List<ZeeTCobrancaTaxaEntity> cobrancaTaxas = cobrancaTaxaRepository.findByIdCobrancaInOrderByIdCobrancaAscIdAsc(idsCobranca);
        List<ZeeTPagamentoTaxaEntity> pagamentoTaxas = findPagamentoTaxas(pagamentos);

        Map<Integer, List<ZeeTCobrancaPrestacaoEntity>> prestacoesPorCobranca = prestacoes.stream()
            .filter(prestacao -> prestacao.getIdCobranca() != null)
            .collect(Collectors.groupingBy(ZeeTCobrancaPrestacaoEntity::getIdCobranca));
        Map<Integer, List<ZeeTPagamentoEntity>> pagamentosPorCobranca = pagamentos.stream()
            .filter(pagamento -> pagamento.getIdCobranca() != null)
            .collect(Collectors.groupingBy(ZeeTPagamentoEntity::getIdCobranca));
        Map<Integer, List<ZeeTPagamentoEntity>> pagamentosPorPrestacao = pagamentos.stream()
            .filter(pagamento -> pagamento.getIdPrestacao() != null)
            .collect(Collectors.groupingBy(ZeeTPagamentoEntity::getIdPrestacao));
        Map<Integer, List<ZeeTSolicitacaoCobrancaEntity>> relacoesPorCobranca = relacoes.stream()
            .filter(relacao -> relacao.getIdCobranca() != null)
            .collect(Collectors.groupingBy(ZeeTSolicitacaoCobrancaEntity::getIdCobranca));
        Map<Integer, List<ZeeTCobrancaTaxaEntity>> taxasPorCobranca = cobrancaTaxas.stream()
            .filter(cobrancaTaxa -> cobrancaTaxa.getIdCobranca() != null)
            .collect(Collectors.groupingBy(ZeeTCobrancaTaxaEntity::getIdCobranca));
        Map<Integer, List<ZeeTPagamentoTaxaEntity>> taxasPorPagamento = pagamentoTaxas.stream()
            .filter(pagamentoTaxa -> pagamentoTaxa.getIdPagamento() != null)
            .collect(Collectors.groupingBy(ZeeTPagamentoTaxaEntity::getIdPagamento));

        Map<Integer, ZeeTSolicitacaoTaxaEntity> solicTaxasPorId = findSolicTaxas(cobrancas);
        Map<Integer, ZeeTTpSolicTaxaEntity> tpSolicTaxasPorId = findTpSolicTaxas(solicTaxasPorId);
        Map<Integer, ZeeTTaxaEntity> taxasPorId = findTaxas(tpSolicTaxasPorId, cobrancaTaxas, pagamentoTaxas);

        return cobrancas.stream()
            .map(cobranca -> toResponse(
                cobranca,
                relacoesPorCobranca.getOrDefault(cobranca.getId(), Collections.emptyList()),
                prestacoesPorCobranca.getOrDefault(cobranca.getId(), Collections.emptyList()),
                pagamentosPorCobranca.getOrDefault(cobranca.getId(), Collections.emptyList()),
                pagamentosPorPrestacao,
                taxasPorCobranca.getOrDefault(cobranca.getId(), Collections.emptyList()),
                taxasPorPagamento,
                solicTaxasPorId,
                tpSolicTaxasPorId,
                taxasPorId
            ))
            .toList();
    }

    private List<ZeeTPagamentoTaxaEntity> findPagamentoTaxas(List<ZeeTPagamentoEntity> pagamentos) {
        List<Integer> idsPagamento = pagamentos.stream()
            .map(ZeeTPagamentoEntity::getId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        return idsPagamento.isEmpty()
            ? Collections.emptyList()
            : pagamentoTaxaRepository.findByIdPagamentoInOrderByIdPagamentoAscIdAsc(idsPagamento);
    }

    private List<ZeeTPagamentoEntity> findPagamentos(List<Integer> idsCobranca, List<ZeeTCobrancaPrestacaoEntity> prestacoes) {
        List<ZeeTPagamentoEntity> pagamentos = new ArrayList<>(pagamentoRepository.findByIdCobrancaInOrderByIdCobrancaAscDataPagamentoDescIdDesc(idsCobranca));
        List<Integer> idsPrestacao = prestacoes.stream()
            .map(ZeeTCobrancaPrestacaoEntity::getId)
            .filter(Objects::nonNull)
            .toList();
        if (!idsPrestacao.isEmpty()) {
            pagamentos.addAll(pagamentoRepository.findByIdPrestacaoInOrderByIdPrestacaoAscDataPagamentoDescIdDesc(idsPrestacao));
        }
        return pagamentos.stream()
            .collect(Collectors.toMap(ZeeTPagamentoEntity::getId, Function.identity(), (left, right) -> left))
            .values()
            .stream()
            .toList();
    }

    private Map<Integer, ZeeTSolicitacaoTaxaEntity> findSolicTaxas(List<ZeeTCobrancaEntity> cobrancas) {
        List<Integer> idsSolicTaxa = cobrancas.stream()
            .map(ZeeTCobrancaEntity::getIdSolicTaxa)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        return idsSolicTaxa.isEmpty()
            ? Collections.emptyMap()
            : solicitacaoTaxaRepository.findAllById(idsSolicTaxa).stream()
                .collect(Collectors.toMap(ZeeTSolicitacaoTaxaEntity::getId, Function.identity()));
    }

    private Map<Integer, ZeeTTpSolicTaxaEntity> findTpSolicTaxas(Map<Integer, ZeeTSolicitacaoTaxaEntity> solicTaxasPorId) {
        List<Integer> idsTpSolicTaxa = solicTaxasPorId.values().stream()
            .map(ZeeTSolicitacaoTaxaEntity::getIdTpSolicTaxa)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        return idsTpSolicTaxa.isEmpty()
            ? Collections.emptyMap()
            : tpSolicTaxaRepository.findAllById(idsTpSolicTaxa).stream()
                .collect(Collectors.toMap(ZeeTTpSolicTaxaEntity::getId, Function.identity()));
    }

    private Map<Integer, ZeeTTaxaEntity> findTaxas(
        Map<Integer, ZeeTTpSolicTaxaEntity> tpSolicTaxasPorId,
        List<ZeeTCobrancaTaxaEntity> cobrancaTaxas,
        List<ZeeTPagamentoTaxaEntity> pagamentoTaxas
    ) {
        Set<Integer> idsTaxa = new LinkedHashSet<>();
        tpSolicTaxasPorId.values().stream()
            .map(ZeeTTpSolicTaxaEntity::getIdTaxa)
            .filter(Objects::nonNull)
            .forEach(idsTaxa::add);
        cobrancaTaxas.stream()
            .map(ZeeTCobrancaTaxaEntity::getIdTaxa)
            .filter(Objects::nonNull)
            .forEach(idsTaxa::add);
        pagamentoTaxas.stream()
            .map(ZeeTPagamentoTaxaEntity::getIdTaxa)
            .filter(Objects::nonNull)
            .forEach(idsTaxa::add);
        return idsTaxa.isEmpty()
            ? Collections.emptyMap()
            : taxaRepository.findAllById(new ArrayList<>(idsTaxa)).stream()
                .collect(Collectors.toMap(ZeeTTaxaEntity::getId, Function.identity()));
    }

    private CobrancaInvestidorResponseDTO toResponse(
        ZeeTCobrancaEntity cobranca,
        List<ZeeTSolicitacaoCobrancaEntity> relacoes,
        List<ZeeTCobrancaPrestacaoEntity> prestacoes,
        List<ZeeTPagamentoEntity> pagamentos,
        Map<Integer, List<ZeeTPagamentoEntity>> pagamentosPorPrestacao,
        List<ZeeTCobrancaTaxaEntity> cobrancaTaxas,
        Map<Integer, List<ZeeTPagamentoTaxaEntity>> taxasPorPagamento,
        Map<Integer, ZeeTSolicitacaoTaxaEntity> solicTaxasPorId,
        Map<Integer, ZeeTTpSolicTaxaEntity> tpSolicTaxasPorId,
        Map<Integer, ZeeTTaxaEntity> taxasPorId
    ) {
        CobrancaInvestidorResponseDTO dto = new CobrancaInvestidorResponseDTO();
        dto.setId(cobranca.getId());
        dto.setNrCobranca(cobranca.getNrCobranca());
        dto.setPathFatura(cobranca.getPathFatura());
        dto.setPathRecibo(cobranca.getPathRecibo());
        dto.setIdInvestidor(cobranca.getIdInvestidor());
        dto.setIdProjeto(cobranca.getIdProjeto());
        dto.setNrProcesso(cobranca.getNrProcesso());
        dto.setIdsSolicitacao(resolveIdsSolicitacao(cobranca, relacoes));
        dto.setIdSolicitacao(cobranca.getIdSolicitacao());
        dto.setIdSolicTaxa(cobranca.getIdSolicTaxa());
        dto.setDataEmissao(cobranca.getDataEmissao());
        dto.setDataVencimento(cobranca.getDataVencimento());
        boolean emAnalise = emAnalise(pagamentos, null);
        BigDecimal divida = parseMoney(cobranca.getValorTotal()).subtract(pagamentos.stream()
            .map(this::resolveValorPago).reduce(BigDecimal.ZERO, BigDecimal::add));
        boolean temDivida = divida.signum() > 0 && !ESTADO_PAGO.equalsIgnoreCase(cobranca.getDmEstado());
        boolean bloqueioGeral = pagamentos.stream().anyMatch(p -> p.getIdPrestacao() == null && temComprovativoEmAnalise(p));
        dto.setEmAnalise(emAnalise);
        dto.setPodePagar(!emAnalise && temDivida);
        dto.setMotivoBloqueioPagamento(emAnalise ? MOTIVO_EM_ANALISE : temDivida ? null : MOTIVO_SEM_DIVIDA);
        dto.setVencido(isVencido(cobranca.getDataVencimento(), cobranca.getDmEstado(), parseMoney(cobranca.getValorDivida())));
        dto.setValorTotal(cobranca.getValorTotal());
        dto.setValorPago(cobranca.getValorPago());
        dto.setValorDivida(cobranca.getValorDivida());
        dto.setTipoLiquidacao(cobranca.getTipoLiquidacao());
        dto.setPeriodicidade(cobranca.getPeriodicidade());
        dto.setNrPrestacao(cobranca.getNrPrestacao());
        dto.setDmEstado(cobranca.getDmEstado());
        dto.setDmEstadoDesc(domainHelper.describe(DomainDescriptionHelper.ESTADO, cobranca.getDmEstado()));
        dto.setUserRegisto(cobranca.getUserRegisto());
        dto.setDataRegisto(cobranca.getDataRegisto());
        dto.setTaxa(toTaxaResponse(cobranca, solicTaxasPorId, tpSolicTaxasPorId, taxasPorId));
        dto.setTaxas(resolveCobrancaTaxas(cobranca, cobrancaTaxas, solicTaxasPorId, tpSolicTaxasPorId, taxasPorId));
        dto.setPrestacoes(prestacoes.stream()
            .map(prestacao -> toPrestacaoResponse(
                prestacao,
                pagamentosPorPrestacao.getOrDefault(prestacao.getId(), Collections.emptyList()),
                bloqueioGeral,
                temDivida,
                taxasPorPagamento,
                taxasPorId
            ))
            .toList());
        dto.setPagamentos(pagamentos.stream()
            .map(pagamento -> toPagamentoResponse(pagamento, taxasPorPagamento.getOrDefault(pagamento.getId(), Collections.emptyList()), taxasPorId))
            .toList());
        return dto;
    }

    private List<Integer> resolveIdsSolicitacao(ZeeTCobrancaEntity cobranca, List<ZeeTSolicitacaoCobrancaEntity> relacoes) {
        Set<Integer> idsSolicitacao = new LinkedHashSet<>();
        if (cobranca.getIdSolicitacao() != null) {
            idsSolicitacao.add(cobranca.getIdSolicitacao());
        }
        relacoes.stream()
            .map(ZeeTSolicitacaoCobrancaEntity::getIdSolicitacao)
            .filter(Objects::nonNull)
            .forEach(idsSolicitacao::add);
        return new ArrayList<>(idsSolicitacao);
    }

    private CobrancaTaxaResponseDTO toTaxaResponse(
        ZeeTCobrancaEntity cobranca,
        Map<Integer, ZeeTSolicitacaoTaxaEntity> solicTaxasPorId,
        Map<Integer, ZeeTTpSolicTaxaEntity> tpSolicTaxasPorId,
        Map<Integer, ZeeTTaxaEntity> taxasPorId
    ) {
        ZeeTSolicitacaoTaxaEntity solicTaxa = solicTaxasPorId.get(cobranca.getIdSolicTaxa());
        if (solicTaxa == null) {
            return null;
        }
        ZeeTTpSolicTaxaEntity tpSolicTaxa = tpSolicTaxasPorId.get(solicTaxa.getIdTpSolicTaxa());
        ZeeTTaxaEntity taxa = tpSolicTaxa != null ? taxasPorId.get(tpSolicTaxa.getIdTaxa()) : null;

        CobrancaTaxaResponseDTO dto = new CobrancaTaxaResponseDTO();
        dto.setIdSolicTaxa(solicTaxa.getId());
        dto.setIdTpSolicTaxa(solicTaxa.getIdTpSolicTaxa());
        dto.setIdTaxa(tpSolicTaxa != null ? tpSolicTaxa.getIdTaxa() : null);
        dto.setCodigoTaxa(taxa != null ? taxa.getCodigo() : null);
        dto.setRefFin(taxa != null ? taxa.getRefFin() : null);
        dto.setDescricao(firstText(
            taxa != null ? taxa.getDescricao() : null,
            tpSolicTaxa != null ? tpSolicTaxa.getDescricao() : null
        ));
        dto.setTipoTaxa(tpSolicTaxa != null ? tpSolicTaxa.getTipoTaxa() : null);
        dto.setTipoTaxaDesc(domainHelper.describe(DomainDescriptionHelper.TIPO_TAXA, dto.getTipoTaxa()));
        dto.setValor(solicTaxa.getValor());
        dto.setValorConfigurado(tpSolicTaxa != null ? tpSolicTaxa.getValor() : null);
        return dto;
    }

    private List<CobrancaTaxaResponseDTO> resolveCobrancaTaxas(
        ZeeTCobrancaEntity cobranca,
        List<ZeeTCobrancaTaxaEntity> cobrancaTaxas,
        Map<Integer, ZeeTSolicitacaoTaxaEntity> solicTaxasPorId,
        Map<Integer, ZeeTTpSolicTaxaEntity> tpSolicTaxasPorId,
        Map<Integer, ZeeTTaxaEntity> taxasPorId
    ) {
        List<CobrancaTaxaResponseDTO> taxas = cobrancaTaxas.stream()
            .map(cobrancaTaxa -> toCobrancaTaxaResponse(cobrancaTaxa, taxasPorId))
            .toList();
        if (!taxas.isEmpty()) {
            return taxas;
        }
        CobrancaTaxaResponseDTO taxa = toTaxaResponse(cobranca, solicTaxasPorId, tpSolicTaxasPorId, taxasPorId);
        return taxa == null ? Collections.emptyList() : List.of(taxa);
    }

    private CobrancaTaxaResponseDTO toCobrancaTaxaResponse(ZeeTCobrancaTaxaEntity cobrancaTaxa, Map<Integer, ZeeTTaxaEntity> taxasPorId) {
        ZeeTTaxaEntity taxa = taxasPorId.get(cobrancaTaxa.getIdTaxa());
        CobrancaTaxaResponseDTO dto = new CobrancaTaxaResponseDTO();
        dto.setId(cobrancaTaxa.getId());
        dto.setIdCobranca(cobrancaTaxa.getIdCobranca());
        dto.setIdTaxa(cobrancaTaxa.getIdTaxa());
        dto.setIdTaxaCond(cobrancaTaxa.getIdTaxaCond());
        dto.setCodigoTaxa(taxa != null ? taxa.getCodigo() : null);
        dto.setRefFin(taxa != null ? taxa.getRefFin() : null);
        dto.setDescricao(taxa != null ? taxa.getDescricao() : null);
        dto.setTipoTaxa(taxa != null ? taxa.getTipoTaxa() : null);
        dto.setTipoTaxaDesc(domainHelper.describe(DomainDescriptionHelper.TIPO_TAXA, dto.getTipoTaxa()));
        dto.setValor(cobrancaTaxa.getValor());
        dto.setValorConfigurado(taxa != null ? taxa.getValor() : null);
        dto.setDmEstado(cobrancaTaxa.getDmEstado());
        dto.setDmEstadoDesc(domainHelper.describe(DomainDescriptionHelper.ESTADO, cobrancaTaxa.getDmEstado()));
        dto.setUserRegisto(cobrancaTaxa.getUserRegisto());
        dto.setDataRegisto(cobrancaTaxa.getDataRegisto());
        return dto;
    }

    private CobrancaTaxaResponseDTO toPagamentoTaxaResponse(ZeeTPagamentoTaxaEntity pagamentoTaxa, Map<Integer, ZeeTTaxaEntity> taxasPorId) {
        ZeeTTaxaEntity taxa = taxasPorId.get(pagamentoTaxa.getIdTaxa());
        CobrancaTaxaResponseDTO dto = new CobrancaTaxaResponseDTO();
        dto.setId(pagamentoTaxa.getId());
        dto.setIdPagamento(pagamentoTaxa.getIdPagamento());
        dto.setIdTaxa(pagamentoTaxa.getIdTaxa());
        dto.setIdTaxaCond(pagamentoTaxa.getIdTaxaCond());
        dto.setCodigoTaxa(taxa != null ? taxa.getCodigo() : null);
        dto.setRefFin(taxa != null ? taxa.getRefFin() : null);
        dto.setDescricao(taxa != null ? taxa.getDescricao() : null);
        dto.setTipoTaxa(taxa != null ? taxa.getTipoTaxa() : null);
        dto.setTipoTaxaDesc(domainHelper.describe(DomainDescriptionHelper.TIPO_TAXA, dto.getTipoTaxa()));
        dto.setValor(pagamentoTaxa.getValor());
        dto.setValorConfigurado(taxa != null ? taxa.getValor() : null);
        dto.setDmEstado(pagamentoTaxa.getDmEstado());
        dto.setDmEstadoDesc(domainHelper.describe(DomainDescriptionHelper.ESTADO, pagamentoTaxa.getDmEstado()));
        dto.setUserRegisto(pagamentoTaxa.getUserRegisto());
        dto.setDataRegisto(pagamentoTaxa.getDataRegisto());
        return dto;
    }

    private CobrancaPrestacaoResponseDTO toPrestacaoResponse(
        ZeeTCobrancaPrestacaoEntity prestacao,
        List<ZeeTPagamentoEntity> pagamentos,
        boolean bloqueioGeral,
        boolean cobrancaTemDivida,
        Map<Integer, List<ZeeTPagamentoTaxaEntity>> taxasPorPagamento,
        Map<Integer, ZeeTTaxaEntity> taxasPorId
    ) {
        CobrancaPrestacaoResponseDTO dto = new CobrancaPrestacaoResponseDTO();
        dto.setId(prestacao.getId());
        dto.setIdCobranca(prestacao.getIdCobranca());
        dto.setIdPagamento(prestacao.getIdPagamento());
        dto.setNrPrestacao(prestacao.getNrPrestacao());
        dto.setValor(prestacao.getValor());
        dto.setDataVencimento(prestacao.getDataVencimento());
        BigDecimal totalPago = pagamentos.stream()
            .map(this::resolveValorPago)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean emAnalise = bloqueioGeral || emAnalise(pagamentos, prestacao.getId());
        boolean temDivida = cobrancaTemDivida && parseMoney(prestacao.getValor()).subtract(totalPago).signum() > 0
            && !ESTADO_PAGO.equalsIgnoreCase(prestacao.getDmEstado());
        dto.setEmAnalise(emAnalise);
        dto.setPodePagar(!emAnalise && temDivida);
        dto.setMotivoBloqueioPagamento(emAnalise ? MOTIVO_EM_ANALISE : temDivida ? null : MOTIVO_SEM_DIVIDA);
        dto.setVencido(isVencido(prestacao.getDataVencimento(), prestacao.getDmEstado(),
            parseMoney(prestacao.getValor()).subtract(totalPago)));
        dto.setDmEstado(prestacao.getDmEstado());
        dto.setDmEstadoDesc(domainHelper.describe(DomainDescriptionHelper.ESTADO, prestacao.getDmEstado()));
        dto.setUserRegisto(prestacao.getUserRegisto());
        dto.setDataRegisto(prestacao.getDataRegisto());
        dto.setPagamentos(pagamentos.stream()
            .map(pagamento -> toPagamentoResponse(pagamento, taxasPorPagamento.getOrDefault(pagamento.getId(), Collections.emptyList()), taxasPorId))
            .toList());
        return dto;
    }

    private boolean isVencido(LocalDate dataVencimento, String estado, BigDecimal valorDivida) {
        return dataVencimento != null
            && dataVencimento.isBefore(LocalDate.now())
            && !ESTADO_PAGO.equalsIgnoreCase(estado)
            && valorDivida.signum() > 0;
    }

    private CobrancaPagamentoResponseDTO toPagamentoResponse(
        ZeeTPagamentoEntity pagamento,
        List<ZeeTPagamentoTaxaEntity> pagamentoTaxas,
        Map<Integer, ZeeTTaxaEntity> taxasPorId
    ) {
        CobrancaPagamentoResponseDTO dto = new CobrancaPagamentoResponseDTO();
        dto.setId(pagamento.getId());
        dto.setIdSolicitacao(pagamento.getIdSolicitacao());
        dto.setIdCobranca(pagamento.getIdCobranca());
        dto.setIdPrestacao(pagamento.getIdPrestacao());
        dto.setIdTpSolicTaxa(pagamento.getIdTpSolicTaxa());
        dto.setIdInvestidor(pagamento.getIdInvestidor());
        dto.setIdPromotor(pagamento.getIdPromotor());
        dto.setIdProjeto(pagamento.getIdProjeto());
        dto.setIdProcesso(pagamento.getIdProcesso());
        dto.setValor(pagamento.getValor());
        dto.setValorPago(pagamento.getValorPago());
        dto.setNrProcesso(pagamento.getNrProcesso());
        dto.setEntidade(pagamento.getEntidade());
        dto.setReferencia(pagamento.getReferencia());
        dto.setSessao(pagamento.getSessao());
        dto.setDuc(pagamento.getDuc());
        dto.setDmEstadoPag(pagamento.getDmEstadoPag());
        dto.setPathComprovativoPagamento(pagamento.getPathComprovativoPagamento());
        dto.setMotivoRejeicao(pagamento.getMotivoRejeicao());
        dto.setUserValidacao(pagamento.getUserValidacao());
        dto.setDataValidacao(pagamento.getDataValidacao());
        dto.setDmEstadoPagDesc(domainHelper.describe(DomainDescriptionHelper.ESTADO, pagamento.getDmEstadoPag()));
        dto.setDataPagamento(pagamento.getDataPagamento());
        dto.setDataRegisto(pagamento.getDataRegisto());
        dto.setUserRegisto(pagamento.getUserRegisto());
        dto.setFormaPagamento(pagamento.getFormaPagamento());
        dto.setOrigemPagamento(pagamento.getOrigemPagamento());
        dto.setNrCheque(pagamento.getNrCheque());
        dto.setNumCheque(pagamento.getNumCheque());
        dto.setFlagIntegracao(pagamento.getFlagIntegracao());
        dto.setDataIntegracao(pagamento.getDataIntegracao());
        dto.setUserIntegracao(pagamento.getUserIntegracao());
        dto.setDmEstado(pagamento.getDmEstado());
        dto.setDmEstadoDesc(domainHelper.describe(DomainDescriptionHelper.ESTADO, pagamento.getDmEstado()));
        dto.setBanco(pagamento.getBanco());
        dto.setLinkDuc(pagamento.getLinkDuc());
        dto.setIdSolicTaxa(pagamento.getIdSolicTaxa());
        dto.setUserPagamento(pagamento.getUserPagamento());
        dto.setIdTaxa(pagamento.getIdTaxa());
        dto.setTaxas(pagamentoTaxas.stream()
            .map(pagamentoTaxa -> toPagamentoTaxaResponse(pagamentoTaxa, taxasPorId))
            .toList());
        return dto;
    }

    private String firstText(String... values) {
        if (values == null) {
            return null;
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }
}
