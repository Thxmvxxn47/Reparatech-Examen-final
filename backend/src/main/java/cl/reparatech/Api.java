package cl.reparatech;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/interno/{owner}")
public class Api {
    private static final Set<String> PUBLIC = Set.of("servicios", "categorias", "dispositivos", "blogs");
    private static final Set<String> CRUD = Set.of("servicios", "categorias", "ordenes", "clientes", "tecnicos", "usuarios");
    private static final Set<String> ESTADOS = Set.of("Recibido", "En diagnóstico", "En reparación", "Listo para retirar", "Cancelado");
    private static final Set<String> ROLES = Set.of("administrador", "recepcionista", "encargado", "tecnico");
    private static final Map<String, String> FIELDS = Map.of(
        "servicios", "nombre descripcion categoria precio tiempoEstimado icono enOferta descuento",
        "categorias", "nombre descripcion icono color activo",
        "ordenes", "clienteId tecnicoId dispositivo marca falla servicioId prioridad fechaEstimada notas diagnostico estado repuestosUsados costoTotal",
        "clientes", "nombre apellido correo telefono direccion password",
        "tecnicos", "nombre apellido correo telefono especialidad activo",
        "usuarios", "nombre apellido correo rol password"
    );
    private final BCryptPasswordEncoder passwords = new BCryptPasswordEncoder();
    private final Records db;
    private final Sessions sessions;
    private final String domain;
    private final RestClient catalog = RestClient.create("http://127.0.0.1:4101");

    Api(Records db, Sessions sessions, @Value("${reparatech.domain}") String domain) {
        this.db = db;
        this.sessions = sessions;
        this.domain = domain;
    }

    @GetMapping("/salud")
    public Map<String,Object> health(@PathVariable String owner) { if (!domain.equals(owner)) throw missing(); return Map.of("name",domain,"pid",ProcessHandle.current().pid()); }

    @GetMapping("/sesion")
    public Map<String, Object> session(@PathVariable String owner, HttpServletRequest request) {
        workshop(owner);
        return staff(request, false);
    }

    @PostMapping("/sesion/renovar")
    public Map<String, Object> renew(@PathVariable String owner, HttpServletRequest request, HttpServletResponse response) {
        workshop(owner);
        var user = staff(request, false);
        sessions.remove(request, response);
        sessions.issue(response, user.get("id"));
        return user;
    }

    @PutMapping("/sesion/perfil")
    public synchronized Map<String, Object> profile(@PathVariable String owner, HttpServletRequest request,
            @RequestBody Map<String, Object> input) {
        workshop(owner);
        String id = staff(request, false).get("id").toString();
        input.remove("rol");
        if (input.containsKey("password")) {
            String current = text(input, "actual");
            if (!passwords.matches(current, (String) require("usuarios", id).get("password"))) {
                throw error(HttpStatus.FORBIDDEN, "La contraseña actual es incorrecta");
            }
        }
        return saveCrud("usuarios", id, input);
    }

    @DeleteMapping("/sesion")
    public Map<String, Boolean> logout(@PathVariable String owner, HttpServletRequest request, HttpServletResponse response) {
        workshop(owner);
        sessions.remove(request, response);
        return Map.of("cerrada", true);
    }

    @PostMapping("/{resource}/login")
    public Map<String, Object> login(@PathVariable String owner, @PathVariable String resource,
            @RequestBody Map<String, Object> input, HttpServletResponse response) {
        workshop(owner);
        if (!Set.of("usuarios", "clientes").contains(resource)) throw missing();
        String email = text(input, "correo").toLowerCase(Locale.ROOT);
        String password = text(input, "password");
        var user = db.list(resource).stream().filter(row -> email.equals(row.get("correo"))).findFirst().orElse(null);
        if (user == null || !(user.get("password") instanceof String hash) || !passwords.matches(password, hash)) {
            throw error(HttpStatus.UNAUTHORIZED, "Correo o contraseña incorrectos");
        }
        if (resource.equals("usuarios")) sessions.issue(response, user.get("id"));
        return clean(user);
    }

    @PostMapping("/clientes/registro")
    @ResponseStatus(HttpStatus.CREATED)
    public synchronized Map<String, Object> register(@PathVariable String owner, @RequestBody Map<String, Object> input) {
        workshop(owner);
        if (text(input, "password").isEmpty()) throw bad("Ingresa una contraseña");
        return saveCrud("clientes", null, input);
    }

    @GetMapping("/{resource}")
    public List<Map<String, Object>> list(@PathVariable String owner, @PathVariable String resource, HttpServletRequest request) {
        access(owner, resource, request, false);
        return db.list(resource).stream().map(row -> view(resource, row)).toList();
    }

    @GetMapping("/{resource}/{id}")
    public Map<String, Object> get(@PathVariable String owner, @PathVariable String resource, @PathVariable String id,
            HttpServletRequest request) {
        access(owner, resource, request, false);
        return view(resource, require(resource, id));
    }

    @PostMapping("/{resource}")
    @ResponseStatus(HttpStatus.CREATED)
    public synchronized Map<String, Object> create(@PathVariable String owner, @PathVariable String resource,
            @RequestBody Map<String, Object> input, HttpServletRequest request) {
        if (resource.equals("compras")) {
            workshop(owner);
            return purchase(input);
        }
        access(owner, resource, request, true);
        return saveCrud(resource, null, input);
    }

    @PutMapping("/{resource}/{id}")
    public synchronized Map<String, Object> update(@PathVariable String owner, @PathVariable String resource, @PathVariable String id,
            @RequestBody Map<String, Object> input, HttpServletRequest request) {
        access(owner, resource, request, true);
        return saveCrud(resource, id, input);
    }

    @DeleteMapping("/{resource}/{id}")
    public synchronized Map<String, Boolean> delete(@PathVariable String owner, @PathVariable String resource, @PathVariable String id,
            HttpServletRequest request) {
        access(owner, resource, request, true);
        if (!CRUD.contains(resource)) throw unsupported();
        var row = require(resource, id);
        if (resource.equals("usuarios")) keepAdministrator(row, "");
        if (Set.of("clientes", "tecnicos").contains(resource)) {
            String field = resource.equals("clientes") ? "clienteId" : "tecnicoId";
            if (db.list("ordenes").stream().anyMatch(order -> id.equals(String.valueOf(order.get(field))))) {
                throw conflict("Este registro está asociado a una orden");
            }
        }
        db.delete(resource, id);
        return Map.of("eliminado", true);
    }

    @PutMapping("/{resource}/{id}/{action}")
    public synchronized Map<String, Object> action(@PathVariable String owner, @PathVariable String resource, @PathVariable String id,
            @PathVariable String action, @RequestBody Map<String, Object> input, HttpServletRequest request) {
        access(owner, resource, request, true);
        var row = require(resource, id);
        switch (resource + "/" + action) {
            case "ordenes/estado" -> {
                String state = text(input, "estado");
                if (!ESTADOS.contains(state)) throw bad("Estado inválido");
                row.put("estado", state);
            }
            case "repuestos/stock" -> {
                long quantity = (long) number(row.get("stock")) + number(input.get("delta"));
                if (quantity < 0 || quantity > Integer.MAX_VALUE) throw conflict("El stock resultante está fuera de rango");
                row.put("stock", quantity);
            }
            case "compras/anulacion" -> {
                if ("Anulada".equals(row.get("estado"))) throw conflict("La compra ya está anulada");
                String reason = text(input, "motivo");
                if (reason.isBlank() || reason.length() > 250) throw bad("Indica un motivo de hasta 250 caracteres");
                row.put("estado", "Anulada");
                row.put("motivo", reason);
                row.put("fechaAnulacion", Instant.now().toString());
            }
            default -> throw unsupported();
        }
        db.put(resource, row);
        return clean(row);
    }

    private Map<String, Object> saveCrud(String resource, String id, Map<String, Object> input) {
        if (!CRUD.contains(resource)) throw unsupported();
        var row = id == null ? new LinkedHashMap<String, Object>() : require(resource, id);
        var update = new LinkedHashMap<String, Object>();
        for (String field : FIELDS.get(resource).split(" ")) {
            if (input.containsKey(field)) update.put(field, input.get(field));
        }
        if ("usuarios".equals(resource) && id != null && update.containsKey("rol")) keepAdministrator(row, text(update, "rol"));
        if (Set.of("clientes", "usuarios").contains(resource)) {
            String password = text(update, "password");
            if (!password.isEmpty()) {
                if (password.length() < 4 || password.length() > 60) throw bad("Usa entre cuatro y 60 caracteres de contraseña");
                update.put("password", passwords.encode(password));
            } else {
                update.remove("password");
                if (resource.equals("usuarios") && id == null) throw bad("Ingresa una contraseña");
            }
        }
        row.putAll(update);
        if (Set.of("clientes", "usuarios").contains(resource)) {
            String email = text(row, "correo").toLowerCase(Locale.ROOT);
            if (!email.contains("@") || text(row, "nombre").isBlank() || text(row, "apellido").isBlank()) {
                throw bad("Completa nombre, apellido y correo");
            }
            if (db.list(resource).stream().anyMatch(other -> email.equals(other.get("correo")) && !String.valueOf(other.get("id")).equals(id))) {
                throw conflict("Ese correo ya está registrado");
            }
            row.put("correo", email);
        }
        if (resource.equals("usuarios") && !ROLES.contains(text(row, "rol"))) throw bad("Rol inválido");
        if (resource.equals("ordenes")) {
            require("clientes", String.valueOf(row.get("clienteId")));
            require("tecnicos", String.valueOf(row.get("tecnicoId")));
            if (text(row, "dispositivo").isBlank() || text(row, "falla").isBlank()) throw bad("Completa dispositivo y falla");
            row.putIfAbsent("estado", "Recibido");
            row.putIfAbsent("repuestosUsados", List.of());
            if (!ESTADOS.contains(row.get("estado"))) throw bad("Estado inválido");
            if (id == null) row.put("fechaIngreso", LocalDate.now(ZoneId.of("America/Santiago")).toString());
        }
        if (resource.equals("servicios")) {
            if (text(row, "nombre").isBlank() || number(row.get("precio")) < 0) throw bad("Nombre o precio inválido");
            int discount = number(row.getOrDefault("descuento", 0));
            if (discount < 0 || discount > 100) throw bad("El descuento debe estar entre 0 y 100");
        }
        if (id == null) {
            int next = db.next();
            row.put("id", switch (resource) {
                case "ordenes" -> "OT-" + next;
                case "servicios" -> "SE" + next;
                default -> next;
            });
        }
        db.put(resource, row);
        return view(resource, row);
    }

    private Map<String, Object> purchase(Map<String, Object> input) {
        String email = text(input, "correo");
        String ref = text(input, "referencia");
        if (!(input.get("servicios") instanceof List<?> serviceIds) || serviceIds.isEmpty() ||
            serviceIds.size() > 30 || !email.contains("@") || ref.isBlank() || ref.length() > 100) {
            throw bad("Compra incompleta");
        }
        var existing = db.list("compras").stream().filter(row -> ref.equals(row.get("referencia"))).findFirst();
        if (existing.isPresent()) {
            var payment = existing.get();
            var originalIds = ((List<?>) payment.get("items")).stream().map(item -> ((Map<?, ?>) item).get("id")).toList();
            if (email.equals(payment.get("correo")) && number(input.get("total")) == number(payment.get("total"))
                && serviceIds.equals(originalIds) && !"Anulada".equals(payment.get("estado"))) return payment;
            throw conflict("La referencia ya corresponde a otra compra o fue anulada");
        }
        var catalogItems = new ArrayList<Map<String, Object>>();
        try {
            List<Map<String, Object>> services = catalog.get().uri("/interno/catalogo/servicios")
                .retrieve().body(new ParameterizedTypeReference<>() {});
            catalogItems.addAll(services);
            if (serviceIds.stream().anyMatch(id -> id instanceof String code && code.startsWith("D"))) {
                List<Map<String, Object>> devices = catalog.get().uri("/interno/catalogo/dispositivos")
                    .retrieve().body(new ParameterizedTypeReference<>() {});
                catalogItems.addAll(devices.stream().filter(row -> row.get("precio") instanceof Number).toList());
            }
        } catch (org.springframework.web.client.RestClientException error) {
            throw error(HttpStatus.SERVICE_UNAVAILABLE, "Catálogo no disponible");
        }
        var items = new ArrayList<Map<String, Object>>();
        long total = 0;
        for (Object id : serviceIds) {
            var service = catalogItems.stream().filter(row -> row.get("id").equals(id)).findFirst()
                .orElseThrow(() -> conflict("Un artículo del carrito ya no está disponible"));
            long price = Records.service("precios").post().uri("/cotizar").body(service).retrieve().body(Long.class);
            total += price;
            items.add(Map.of("id", id, "nombre", service.get("nombre"), "precio", price));
        }
        if (total != number(input.get("total"))) throw conflict("El precio cambió. Vuelve a armar el carrito.");
        Map<String, Object> result = Map.of("id", UUID.randomUUID().toString(), "referencia", ref, "correo", email,
            "items", items, "total", total, "fecha", Instant.now().toString(), "estado", "Pagada (simulación)");
        var purchase = new LinkedHashMap<>(result);
        if (input.get("cliente") instanceof Map<?, ?> customer) {
            purchase.put("cliente", Map.of("nombre", String.valueOf(customer.get("nombre")),
                "apellido", String.valueOf(customer.get("apellido"))));
        }
        if (input.get("entrega") instanceof Map<?, ?> delivery) {
            purchase.put("entrega", Map.of("calle", String.valueOf(delivery.get("calle")),
                "comuna", String.valueOf(delivery.get("comuna")), "region", String.valueOf(delivery.get("region"))));
        }
        db.put("compras", purchase);
        return purchase;
    }

    private static final Map<String, Integer> DEVICE_PRICES = Map.ofEntries(
        Map.entry("D001", 1199990), Map.entry("D002", 649990),
        Map.entry("D003", 1099990), Map.entry("D004", 649990),
        Map.entry("D005", 799990), Map.entry("D006", 749990),
        Map.entry("D007", 1299990), Map.entry("D008", 649990),
        Map.entry("D009", 1099990), Map.entry("D010", 399990),
        Map.entry("D011", 1799990), Map.entry("D012", 999990),
        Map.entry("D013", 1199990), Map.entry("D014", 1399990)
    );

    private Map<String, Object> view(String resource, Map<String, Object> row) {
        if ("dispositivos".equals(resource)) {
            Integer price = DEVICE_PRICES.get(row.get("id"));
            if (price != null) {
                var device = new LinkedHashMap<>(row);
                device.put("precio", price);
                return clean(device);
            }
        }
        if (resource.equals("tecnicos")) {
            var id = row.get("id");
            long active = db.list("ordenes").stream().filter(order -> id.equals(order.get("tecnicoId")))
                .filter(order -> !Set.of("Listo para retirar", "Cancelado").contains(order.get("estado"))).count();
            row.put("ordenesActivas", active);
        }
        return clean(row);
    }

    private void keepAdministrator(Map<String, Object> row, String newRole) {
        if ("administrador".equals(row.get("rol")) && !"administrador".equals(newRole) &&
            db.list("usuarios").stream().filter(user -> "administrador".equals(user.get("rol"))).count() == 1) {
            throw conflict("Debe quedar al menos un administrador");
        }
    }

    private void access(String owner, String resource, HttpServletRequest request, boolean write) {
        if (!domain.equals(owner) || !Records.DOMAINS.get(domain).contains(resource)) throw missing();
        if (domain.equals("taller")) staff(request, resource.equals("usuarios"));
        if (domain.equals("catalogo") && (write || !PUBLIC.contains(resource)) &&
            (request.getHeader("X-Reparatech-Staff") == null ||
             !request.getHeader("X-Reparatech-Staff").equals(System.getenv("REPARATECH_GATEWAY_SECRET")))) {
            throw error(HttpStatus.UNAUTHORIZED, "Inicia sesión en el panel");
        }
    }

    private void workshop(String owner) {
        if (!domain.equals("taller") || !domain.equals(owner)) throw missing();
    }

    private Map<String, Object> staff(HttpServletRequest request, boolean administratorsOnly) {
        String id = sessions.user(request);
        var row = id == null ? null : db.get("usuarios", id);
        if (row == null) throw error(HttpStatus.UNAUTHORIZED, "Inicia sesión en el panel");
        if (administratorsOnly && !"administrador".equals(row.get("rol"))) throw error(HttpStatus.FORBIDDEN, "Se requiere rol administrador");
        return clean(row);
    }

    private Map<String, Object> require(String resource, String id) {
        var row = db.get(resource, id);
        if (row == null) throw missing();
        return row;
    }

    private static Map<String, Object> clean(Map<String, Object> row) {
        var result = new LinkedHashMap<>(row);
        result.remove("password");
        return result;
    }

    private static String text(Map<String, Object> row, String field) {
        return row.get(field) instanceof String value ? value.strip() : "";
    }

    private static int number(Object input) {
        if (input instanceof Integer value) return value;
        try { return Integer.parseInt(String.valueOf(input)); }
        catch (NumberFormatException error) { throw bad("Se esperaba un número entero"); }
    }

    private static ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }

    private static ResponseStatusException missing() { return error(HttpStatus.NOT_FOUND, "Registro o ruta no disponible"); }
    private static ResponseStatusException bad(String message) { return error(HttpStatus.BAD_REQUEST, message); }
    private static ResponseStatusException conflict(String message) { return error(HttpStatus.CONFLICT, message); }
    private static ResponseStatusException unsupported() { return error(HttpStatus.METHOD_NOT_ALLOWED, "Operación no disponible"); }
}
