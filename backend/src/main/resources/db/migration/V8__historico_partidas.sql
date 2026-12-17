-- =====================================================================
-- V8 · Partidas de temporadas anteriores, una fila por jugador y partida
-- SQL compatible con MySQL 8 y con H2 en modo MySQL (tests).
--
-- Para la gráfica de la ficha del jugador. Como el resto del historial (V7), va
-- aparte de las partidas del juego y no suma puntos en la temporada actual.
-- =====================================================================

CREATE TABLE historico_partida (
    id_historico     BIGINT AUTO_INCREMENT PRIMARY KEY,
    id_jugador_real  BIGINT         NOT NULL,
    temporada        VARCHAR(10)    NOT NULL,
    split            VARCHAR(40)    NOT NULL,
    fecha            DATETIME(6)    NOT NULL,
    rival            VARCHAR(100),
    campeon          VARCHAR(40),
    kills            INT            NOT NULL,
    deaths           INT            NOT NULL,
    assists          INT            NOT NULL,
    cs               INT            NOT NULL,
    vision_score     INT            NOT NULL,
    victoria         BOOLEAN        NOT NULL,
    puntos           DECIMAL(8,2)   NOT NULL,
    CONSTRAINT fk_historico_partida_jugador FOREIGN KEY (id_jugador_real)
        REFERENCES jugador_real (id_jugador_real) ON DELETE CASCADE
);

CREATE INDEX idx_historico_partida ON historico_partida (id_jugador_real, fecha);
