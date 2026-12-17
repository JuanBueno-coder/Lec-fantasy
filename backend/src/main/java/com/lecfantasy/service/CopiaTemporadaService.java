package com.lecfantasy.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.StringJoiner;

/**
 * Copia en SQL de las tablas que cambia el reinicio de temporada, para poder deshacerlo. Ejecutar el archivo
 * devuelve esas tablas a como estaban. No incluye usuarios, así que no lleva correos ni contraseñas.
 */
@Service
public class CopiaTemporadaService {

    private static final List<String> TABLAS = List.of("jornada", "partida_real", "jugador_real",
            "estadistica_jugador_partida", "equipo_fantasy", "plantilla_jugador", "transaccion", "mejora_aplicada",
            "puntuacion_jornada", "historial_valor");
    private static final int FILAS_POR_INSERT = 200;
    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSSSSS");

    private final JdbcTemplate jdbc;

    public CopiaTemporadaService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Todas las tablas del mismo instante, aunque alguien fiche mientras tanto. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public String generar() {
        StringBuilder sql = new StringBuilder("-- LEC Fantasy: copia anterior al reinicio de temporada\n");
        sql.append("-- Al ejecutarla se pierde lo que haya cambiado en estas tablas desde entonces.\n");
        sql.append("SET FOREIGN_KEY_CHECKS = 0;\n");
        for (String tabla : TABLAS) {
            sql.append("DELETE FROM ").append(tabla).append(";\n");
            insertar(sql, tabla);
        }
        return sql.append("SET FOREIGN_KEY_CHECKS = 1;\n").toString();
    }

    private void insertar(StringBuilder sql, String tabla) {
        jdbc.query("SELECT * FROM " + tabla + " ORDER BY 1", rs -> {
            ResultSetMetaData meta = rs.getMetaData();
            StringJoiner columnas = new StringJoiner(", ", "INSERT INTO " + tabla + " (", ") VALUES\n");
            for (int c = 1; c <= meta.getColumnCount(); c++) {
                columnas.add(meta.getColumnName(c));
            }
            int fila = 0;
            while (rs.next()) {
                sql.append(fila % FILAS_POR_INSERT == 0 ? (fila == 0 ? "" : ";\n") + columnas : ",\n");
                StringJoiner valores = new StringJoiner(", ", "(", ")");
                for (int c = 1; c <= meta.getColumnCount(); c++) {
                    valores.add(literal(rs.getObject(c)));
                }
                sql.append(valores);
                fila++;
            }
            if (fila > 0) {
                sql.append(";\n");
            }
            return null;
        });
    }

    static String literal(Object valor) {
        return switch (valor) {
            case null -> "NULL";
            case Boolean b -> b ? "1" : "0";
            case BigDecimal d -> d.toPlainString();
            case Number n -> n.toString();
            case Timestamp t -> "'" + FECHA_HORA.format(t.toLocalDateTime()) + "'";
            case LocalDateTime t -> "'" + FECHA_HORA.format(t) + "'";
            default -> "'" + valor.toString().replace("\\", "\\\\").replace("'", "''") + "'";
        };
    }
}
