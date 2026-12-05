package cl.reparatech;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Repository;

@Repository
public class Records {
    static final Map<String, List<String>> DOMAINS = Map.of(
        "catalogo", List.of("servicios", "categorias", "dispositivos", "blogs", "repuestos"),
        "taller", List.of("ordenes", "tecnicos", "clientes", "usuarios", "compras")
    );
    private static final TypeReference<Map<String, List<Map<String, Object>>>> SEED = new TypeReference<>() {};
    private static final TypeReference<Map<String, Object>> ROW = new TypeReference<>() {};
    final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final String domain;

    Records(JdbcTemplate jdbc, ObjectMapper json, @Value("${reparatech.domain}") String domain) {
        this.jdbc = jdbc;
        this.json = json;
        this.domain = domain;
    }

    private static final List<String> RESOURCES = List.of("servicios","categorias","dispositivos","blogs","repuestos","ordenes","tecnicos","clientes","usuarios","compras","precios");
    static org.springframework.web.client.RestClient service(String name) {
        return org.springframework.web.client.RestClient.builder().baseUrl("http://127.0.0.1:" + (4103+RESOURCES.indexOf(name))).defaultHeader("X-Internal-Key",System.getenv("REPARATECH_GATEWAY_SECRET")).build();
    }

    @PostConstruct
    void setup() throws IOException {
        jdbc.execute("CREATE TABLE IF NOT EXISTS registros (recurso VARCHAR(25), codigo VARCHAR(120), datos CLOB NOT NULL, PRIMARY KEY (recurso, codigo))");
        jdbc.execute("CREATE TABLE IF NOT EXISTS metadata (clave VARCHAR(40) PRIMARY KEY, valor VARCHAR(120) NOT NULL)");
        jdbc.execute("CREATE SEQUENCE IF NOT EXISTS nuevos_ids START WITH 100");
        if (jdbc.queryForObject("SELECT COUNT(*) FROM metadata WHERE clave='semilla'", Integer.class) == 0) {
        try (var input = getClass().getResourceAsStream("/demo.json")) {
            var seed = json.readValue(input, SEED);
            for (String resource : DOMAINS.get(domain)) {
                for (var row : seed.getOrDefault(resource, List.of())) {
                    if (row.get("password") instanceof String password) row.put("password", passwords.encode(password));
                    jdbc.update("INSERT INTO registros VALUES(?, ?, ?)",resource,row.get("id").toString(),json.writeValueAsString(row));
                }
            }
        }
        jdbc.update("INSERT INTO metadata VALUES ('semilla', '1')");
        }
        for (String resource : DOMAINS.get(domain)) {
            var old = jdbc.query("SELECT datos FROM registros WHERE recurso=?", (rs,i)->decode(rs.getString(1)), resource);
            service(resource).post().uri("/importar").body(old).retrieve().toBodilessEntity();
        }
    }

    List<Map<String, Object>> list(String resource) {
        return service(resource).get().uri("/items").retrieve().body(new org.springframework.core.ParameterizedTypeReference<List<Map<String,Object>>>(){});
    }

    Map<String, Object> get(String resource, Object id) {
        return service(resource).get().uri("/items/{id}",id).retrieve().body(new org.springframework.core.ParameterizedTypeReference<Map<String,Object>>(){});
    }

    int next() {
        return jdbc.queryForObject("SELECT NEXT VALUE FOR nuevos_ids", Integer.class);
    }

    void put(String resource, Map<String, Object> item) {
        service(resource).put().uri("/items").body(item).retrieve().toBodilessEntity();
    }

    void delete(String resource, String id) {
        service(resource).delete().uri("/items/{id}",id).retrieve().toBodilessEntity();
    }

    private Map<String, Object> decode(String input) {
        try {
            return json.readValue(input, ROW);
        } catch (IOException error) {
            throw new IllegalStateException("Registro inválido", error);
        }
    }
}
