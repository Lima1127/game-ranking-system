package com.gameranking.domain.model;

import com.gameranking.domain.enums.UserRole;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;
import java.time.OffsetDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "users")
public class User extends AuditableEntity {

    @Id
    private UUID id;

    @Column(name = "display_name", nullable = false, length = 120)
    private String displayName;

    // Usuario de login (ex.: samy). Sempre em minusculas; regra em UsuarioDeLogin.
    @Column(nullable = false, unique = true, length = 20)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;

    @Column(nullable = false)
    private Boolean active;

    @Column(name = "avatar_storage_key", length = 255)
    private String avatarStorageKey;

    @Column(name = "avatar_content_type", length = 120)
    private String avatarContentType;

    @Column(name = "avatar_file_size_bytes")
    private Long avatarFileSizeBytes;

    @Column(name = "avatar_uploaded_at")
    private OffsetDateTime avatarUploadedAt;

    // SteamID64 do perfil vinculado pelo login da Steam (null = sem vinculo). Visivel para o grupo.
    @Column(name = "steam_id", length = 20)
    private String steamId;

    @Column(name = "steam_linked_at")
    private OffsetDateTime steamLinkedAt;

    /** ID da conta do Discord vinculada (null = sem vinculo). Usado para marcar a pessoa (@nome) nos avisos. */
    @Column(name = "discord_user_id", length = 25)
    private String discordUserId;

    @Column(name = "discord_username", length = 100)
    private String discordUsername;

    @Column(name = "discord_linked_at")
    private OffsetDateTime discordLinkedAt;

    /** false = a pessoa pediu para nao ser marcada (o nome continua aparecendo nos avisos). */
    @Builder.Default
    @Column(name = "discord_mentions", nullable = false)
    private Boolean discordMentions = true;

    /** ID do Discord para marcar a pessoa, ou null se nao vinculou ou desligou as marcacoes. */
    public String discordMentionId() {
        return discordUserId != null && !Boolean.FALSE.equals(discordMentions) ? discordUserId : null;
    }
}
