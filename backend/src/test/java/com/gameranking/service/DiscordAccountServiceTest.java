package com.gameranking.service;

import com.gameranking.common.exception.BusinessException;
import com.gameranking.domain.enums.UserRole;
import com.gameranking.domain.model.DiscordLinkRequest;
import com.gameranking.domain.model.User;
import com.gameranking.notification.DiscordOAuthClient;
import com.gameranking.repository.DiscordLinkRequestRepository;
import com.gameranking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DiscordAccountServiceTest {

    private static final String URL = "https://reviradao.onrender.com";
    private static final String CALLBACK = URL + "/api/v1/discord/callback";

    private final DiscordLinkRequestRepository linkRepository = mock(DiscordLinkRequestRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final DiscordOAuthClient oauth = mock(DiscordOAuthClient.class);
    private final AdminAuditLogService auditLog = mock(AdminAuditLogService.class);
    private final DiscordAccountService service = new DiscordAccountService(linkRepository, userRepository, oauth, auditLog, URL + "/");

    private User ana;

    @BeforeEach
    void setUp() {
        ana = User.builder().id(UUID.randomUUID()).displayName("Ana").role(UserRole.USER).active(true).build();
        when(userRepository.findById(ana.getId())).thenReturn(Optional.of(ana));
        when(oauth.configurado()).thenReturn(true);
        when(oauth.authorizeUrl(anyString(), anyString())).thenAnswer(inv -> DiscordOAuthClient.AUTHORIZE_URL + "?state=" + inv.getArgument(1));
        when(linkRepository.findAllByUserIdAndUsedAtIsNull(any())).thenReturn(List.of());
    }

    @Test
    void iniciarGuardaSoOHashDoCodigoEMandaParaOAutorizarDoDiscord() {
        String url = service.startLink(ana.getId());

        ArgumentCaptor<DiscordLinkRequest> salvo = ArgumentCaptor.forClass(DiscordLinkRequest.class);
        verify(linkRepository).save(salvo.capture());
        String state = url.substring(url.indexOf("state=") + 6);
        assertThat(url).startsWith(DiscordOAuthClient.AUTHORIZE_URL + "?");
        assertThat(salvo.getValue().getStateHash()).isEqualTo(PasswordResetService.hash(state)).isNotEqualTo(state);
        verify(oauth).authorizeUrl(eq(CALLBACK), eq(state));
    }

    @Test
    void semConfiguracaoNaoDeixaIniciar() {
        when(oauth.configurado()).thenReturn(false);

        assertThatThrownBy(() -> service.startLink(ana.getId())).isInstanceOf(BusinessException.class);
        assertThat(service.status(ana.getId()).disponivel()).isFalse();
    }

    @Test
    void retornoValidoVinculaELigaAsMarcacoes() {
        pedidoValido("abc");
        when(oauth.identificar("codigo", CALLBACK)).thenReturn(Optional.of(new DiscordOAuthClient.DiscordUser("123456789012345678", "ana.gamer")));
        when(userRepository.findByDiscordUserId("123456789012345678")).thenReturn(Optional.empty());

        assertThat(service.completeLink("abc", "codigo", null)).isEqualTo(DiscordAccountService.LinkResult.LINKED);
        assertThat(ana.getDiscordUserId()).isEqualTo("123456789012345678");
        assertThat(ana.getDiscordUsername()).isEqualTo("ana.gamer");
        assertThat(ana.discordMentionId()).isEqualTo("123456789012345678");
        verify(auditLog).logAboutUser(eq(ana), eq("DISCORD_LINKED"), eq(ana), anyString());
    }

    @Test
    void codigoVencidoOuJaUsadoNaoVale() {
        DiscordLinkRequest vencido = pedidoValido("abc");
        vencido.setExpiresAt(OffsetDateTime.now().minusMinutes(1));
        assertThat(service.completeLink("abc", "codigo", null)).isEqualTo(DiscordAccountService.LinkResult.EXPIRED);

        DiscordLinkRequest usado = pedidoValido("def");
        usado.setUsedAt(OffsetDateTime.now());
        assertThat(service.completeLink("def", "codigo", null)).isEqualTo(DiscordAccountService.LinkResult.EXPIRED);

        assertThat(service.completeLink(null, "codigo", null)).isEqualTo(DiscordAccountService.LinkResult.INVALID);
        verify(oauth, never()).identificar(anyString(), anyString());
    }

    @Test
    void cancelarNoDiscordGastaOCodigoENaoVincula() {
        DiscordLinkRequest pedido = pedidoValido("abc");

        assertThat(service.completeLink("abc", null, "access_denied")).isEqualTo(DiscordAccountService.LinkResult.CANCELLED);
        assertThat(pedido.getUsedAt()).isNotNull();
        assertThat(ana.getDiscordUserId()).isNull();
    }

    @Test
    void contaDoDiscordDeOutroJogadorNaoPodeSerUsada() {
        pedidoValido("abc");
        User bia = User.builder().id(UUID.randomUUID()).displayName("Bia").role(UserRole.USER).active(true).build();
        when(oauth.identificar("codigo", CALLBACK)).thenReturn(Optional.of(new DiscordOAuthClient.DiscordUser("123456789012345678", "bia")));
        when(userRepository.findByDiscordUserId("123456789012345678")).thenReturn(Optional.of(bia));

        assertThat(service.completeLink("abc", "codigo", null)).isEqualTo(DiscordAccountService.LinkResult.IN_USE);
        assertThat(ana.getDiscordUserId()).isNull();
    }

    @Test
    void desligarMarcacoesMantemOVinculoMasParaDeMarcar() {
        ana.setDiscordUserId("123456789012345678");
        ana.setDiscordUsername("ana.gamer");

        DiscordAccountService.Status status = service.setMentions(ana.getId(), false);

        assertThat(status.marcacoes()).isFalse();
        assertThat(ana.getDiscordUserId()).isEqualTo("123456789012345678");
        assertThat(ana.discordMentionId()).isNull();
    }

    @Test
    void desvincularApagaOsDadosDoDiscord() {
        ana.setDiscordUserId("123456789012345678");
        ana.setDiscordUsername("ana.gamer");

        service.unlink(ana.getId());

        assertThat(ana.getDiscordUserId()).isNull();
        assertThat(ana.getDiscordUsername()).isNull();
        verify(auditLog).logAboutUser(eq(ana), eq("DISCORD_UNLINKED"), eq(ana), anyString());
    }

    private DiscordLinkRequest pedidoValido(String state) {
        DiscordLinkRequest pedido = DiscordLinkRequest.builder()
                .id(UUID.randomUUID())
                .user(ana)
                .stateHash(PasswordResetService.hash(state))
                .createdAt(OffsetDateTime.now())
                .expiresAt(OffsetDateTime.now().plusMinutes(10))
                .build();
        when(linkRepository.findByStateHash(PasswordResetService.hash(state))).thenReturn(Optional.of(pedido));
        return pedido;
    }
}
