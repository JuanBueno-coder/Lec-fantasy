-- =====================================================================
-- V7 · Historial de temporadas anteriores (resumen por split)
-- SQL compatible con MySQL 8 y con H2 en modo MySQL (tests).
--
-- Va en tablas aparte de partida_real / estadistica_jugador_partida a propósito:
-- es solo informativo y así no puede sumar puntos ni medias en la temporada actual.
-- =====================================================================

CREATE TABLE historico_jugador (
    id_historico     BIGINT AUTO_INCREMENT PRIMARY KEY,
    id_jugador_real  BIGINT         NOT NULL,
    temporada        VARCHAR(10)    NOT NULL,
    split            VARCHAR(40)    NOT NULL,
    orden            INT            NOT NULL,
    equipo           VARCHAR(100)   NOT NULL,
    partidas         INT            NOT NULL,
    victorias        INT            NOT NULL,
    kills            INT            NOT NULL,
    deaths           INT            NOT NULL,
    assists          INT            NOT NULL,
    cs               INT            NOT NULL,
    vision_score     INT            NOT NULL,
    puntos           DECIMAL(10,2)  NOT NULL,
    CONSTRAINT uk_historico_jugador UNIQUE (id_jugador_real, temporada, split, equipo),
    CONSTRAINT fk_historico_jugador FOREIGN KEY (id_jugador_real)
        REFERENCES jugador_real (id_jugador_real) ON DELETE CASCADE
);

CREATE TABLE historico_equipo (
    id_historico     BIGINT AUTO_INCREMENT PRIMARY KEY,
    id_equipo_pro    BIGINT         NOT NULL,
    temporada        VARCHAR(10)    NOT NULL,
    split            VARCHAR(40)    NOT NULL,
    orden            INT            NOT NULL,
    partidas         INT            NOT NULL,
    victorias        INT            NOT NULL,
    kills            INT            NOT NULL,
    deaths           INT            NOT NULL,
    assists          INT            NOT NULL,
    puntos           DECIMAL(10,2)  NOT NULL,
    CONSTRAINT uk_historico_equipo UNIQUE (id_equipo_pro, temporada, split),
    CONSTRAINT fk_historico_equipo FOREIGN KEY (id_equipo_pro)
        REFERENCES equipo_pro (id_equipo_pro) ON DELETE CASCADE
);
