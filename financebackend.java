import com.sun.net.httpserver.*;
import java.io.*;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.sql.*;
import java.util.*;
import java.util.stream.Collectors;

public class financebackend {

    private static final String DB_URL = "jdbc:sqlite:finance.db";
    private static final int PORT = 7070;

    public static void main(String[] args) throws Exception {

        Class.forName("org.sqlite.JDBC");

        try (Connection conn = DriverManager.getConnection(DB_URL);
             Statement stmt = conn.createStatement()) {

            stmt.execute("CREATE TABLE IF NOT EXISTS transactions (" +
                    "trans_id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "amount REAL," +
                    "type TEXT," +
                    "category TEXT," +
                    "date TEXT)");

            stmt.execute("CREATE TABLE IF NOT EXISTS budget (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "category TEXT," +
                    "amount REAL," +
                    "month TEXT)");
        }

        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);

        server.createContext("/api/transactions", new ApiHandler());
        server.createContext("/api/budget", new BudgetHandler()); // handles /api/budget AND /api/budget/1
        server.createContext("/", new StaticHandler());            // must be LAST

        server.setExecutor(null);
        server.start();

        System.out.println("Server running at http://localhost:" + PORT);
    }

    // ================= STATIC =================
    static class StaticHandler implements HttpHandler {
        public void handle(HttpExchange exchange) throws IOException {

            String path = exchange.getRequestURI().getPath();
            if (path.equals("/")) path = "/index.html";

            File file = new File("public" + path);

            if (file.exists()) {
                byte[] content = Files.readAllBytes(file.toPath());
                exchange.getResponseHeaders().set("Content-Type", getType(path));
                exchange.sendResponseHeaders(200, content.length);
                OutputStream os = exchange.getResponseBody();
                os.write(content);
                os.close();
            } else {
                exchange.sendResponseHeaders(404, -1);
            }
        }

        private String getType(String path) {
            if (path.endsWith(".html")) return "text/html";
            if (path.endsWith(".css")) return "text/css";
            if (path.endsWith(".js")) return "application/javascript";
            return "text/plain";
        }
    }

    // ================= TRANSACTION API =================
    static class ApiHandler implements HttpHandler {

        public void handle(HttpExchange exchange) throws IOException {

            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
            exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");

            if ("OPTIONS".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            try {
                switch (exchange.getRequestMethod()) {
                    case "GET":    handleGet(exchange);    break;
                    case "POST":   handlePost(exchange);   break;
                    case "DELETE": handleDelete(exchange); break;
                    default:       exchange.sendResponseHeaders(405, -1);
                }
            } catch (Exception e) {
                e.printStackTrace();
                exchange.sendResponseHeaders(500, -1);
            }
        }

        private void handleGet(HttpExchange exchange) throws Exception {

            List<String> list = new ArrayList<>();

            try (Connection conn = DriverManager.getConnection(DB_URL);
                 Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT * FROM transactions")) {

                while (rs.next()) {
                    String json = String.format(
                            "{\"trans_id\":%d,\"amount\":%s,\"type\":\"%s\",\"category\":\"%s\",\"date\":\"%s\"}",
                            rs.getInt("trans_id"),
                            rs.getDouble("amount"),
                            rs.getString("type"),
                            rs.getString("category"),
                            rs.getString("date")
                    );
                    list.add(json);
                }
            }

            sendJSON(exchange, "[" + String.join(",", list) + "]");
        }

        private void handlePost(HttpExchange exchange) throws Exception {

            String body = read(exchange);
            System.out.println("Transaction POST body: " + body);

            String amount   = get(body, "amount");
            String type     = get(body, "type");
            String category = get(body, "category");
            String date     = get(body, "date");

            try (Connection conn = DriverManager.getConnection(DB_URL);
                 PreparedStatement ps = conn.prepareStatement(
                         "INSERT INTO transactions (amount, type, category, date) VALUES (?, ?, ?, ?)")) {

                ps.setDouble(1, Double.parseDouble(amount));
                ps.setString(2, type);
                ps.setString(3, category);
                ps.setString(4, date);
                ps.executeUpdate();
            }

            send(exchange, "Added");
        }

        private void handleDelete(HttpExchange exchange) throws Exception {

            String path = exchange.getRequestURI().getPath();
            String id = path.split("/")[3];

            try (Connection conn = DriverManager.getConnection(DB_URL);
                 PreparedStatement ps = conn.prepareStatement(
                         "DELETE FROM transactions WHERE trans_id=?")) {

                ps.setInt(1, Integer.parseInt(id));
                ps.executeUpdate();
            }

            send(exchange, "Deleted");
        }

        private String read(HttpExchange ex) throws IOException {
            return new BufferedReader(new InputStreamReader(ex.getRequestBody()))
                    .lines().collect(Collectors.joining());
        }

        private void send(HttpExchange ex, String msg) throws IOException {
            ex.sendResponseHeaders(200, msg.length());
            OutputStream os = ex.getResponseBody();
            os.write(msg.getBytes());
            os.close();
        }

        private void sendJSON(HttpExchange ex, String json) throws IOException {
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, json.length());
            OutputStream os = ex.getResponseBody();
            os.write(json.getBytes());
            os.close();
        }

        private String get(String json, String key) {
            String pattern = "\"" + key + "\"\\s*:\\s*\"?([^\"\\s,}]+)\"?";
            java.util.regex.Matcher m =
                    java.util.regex.Pattern.compile(pattern).matcher(json);
            return m.find() ? m.group(1).trim() : "";
        }
    }

    // ================= BUDGET API =================
    static class BudgetHandler implements HttpHandler {

        public void handle(HttpExchange exchange) throws IOException {

            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            exchange.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
            exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type");

            if ("OPTIONS".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }

            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();

            System.out.println("BudgetHandler => method:" + method + " path:" + path);

            try {
                switch (method) {
                    case "GET":    handleGet(exchange);    break;
                    case "POST":   handlePost(exchange);   break;
                    case "PUT":    handlePut(exchange);    break;
                    case "DELETE": handleDelete(exchange); break;
                    default:       exchange.sendResponseHeaders(405, -1);
                }
            } catch (Exception e) {
                e.printStackTrace();
                exchange.sendResponseHeaders(500, -1);
            }
        }

        private void handleGet(HttpExchange exchange) throws Exception {

            List<String> list = new ArrayList<>();

            try (Connection conn = DriverManager.getConnection(DB_URL);
                 Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT * FROM budget")) {

                while (rs.next()) {
                    String json = String.format(
                            "{\"id\":%d,\"category\":\"%s\",\"amount\":%s,\"month\":\"%s\"}",
                            rs.getInt("id"),
                            rs.getString("category"),
                            rs.getDouble("amount"),
                            rs.getString("month")
                    );
                    list.add(json);
                }
            }

            sendJSON(exchange, "[" + String.join(",", list) + "]");
        }

        private void handlePost(HttpExchange exchange) throws Exception {

            String body = read(exchange);
            System.out.println("Budget POST body: " + body);

            String category = get(body, "category");
            String amount   = get(body, "amount");
            String month    = get(body, "month");

            System.out.println("Parsed => category:" + category + " amount:" + amount + " month:" + month);

            if (category.isEmpty() || amount.isEmpty() || month.isEmpty()) {
                String err = "Missing fields";
                exchange.sendResponseHeaders(400, err.length());
                exchange.getResponseBody().write(err.getBytes());
                exchange.getResponseBody().close();
                return;
            }

            try (Connection conn = DriverManager.getConnection(DB_URL);
                 PreparedStatement ps = conn.prepareStatement(
                         "INSERT INTO budget (category, amount, month) VALUES (?, ?, ?)")) {

                ps.setString(1, category);
                ps.setDouble(2, Double.parseDouble(amount.trim()));
                ps.setString(3, month);
                ps.executeUpdate();
            }

            send(exchange, "Budget Added");
        }

        private void handlePut(HttpExchange exchange) throws Exception {

            String path = exchange.getRequestURI().getPath();
            // extract id from /api/budget/1
            String idStr = path.substring(path.lastIndexOf("/") + 1).trim();
            System.out.println("PUT id: " + idStr);

            if (idStr.isEmpty() || idStr.equals("budget")) {
                String err = "Missing id";
                exchange.sendResponseHeaders(400, err.length());
                exchange.getResponseBody().write(err.getBytes());
                exchange.getResponseBody().close();
                return;
            }

            int id = Integer.parseInt(idStr);

            String body = read(exchange);
            System.out.println("PUT body: " + body);

            String amount = get(body, "amount");
            System.out.println("PUT amount: " + amount);

            if (amount.isEmpty()) {
                String err = "Missing amount";
                exchange.sendResponseHeaders(400, err.length());
                exchange.getResponseBody().write(err.getBytes());
                exchange.getResponseBody().close();
                return;
            }

            try (Connection conn = DriverManager.getConnection(DB_URL);
                 PreparedStatement ps = conn.prepareStatement(
                         "UPDATE budget SET amount=? WHERE id=?")) {

                ps.setDouble(1, Double.parseDouble(amount.trim()));
                ps.setInt(2, id);
                int rows = ps.executeUpdate();
                System.out.println("PUT rows updated: " + rows);
            }

            send(exchange, "Budget Updated");
        }

        private void handleDelete(HttpExchange exchange) throws Exception {

            String path = exchange.getRequestURI().getPath();
            // extract id from /api/budget/1
            String idStr = path.substring(path.lastIndexOf("/") + 1).trim();
            System.out.println("DELETE id: " + idStr);

            if (idStr.isEmpty() || idStr.equals("budget")) {
                String err = "Missing id";
                exchange.sendResponseHeaders(400, err.length());
                exchange.getResponseBody().write(err.getBytes());
                exchange.getResponseBody().close();
                return;
            }

            int id = Integer.parseInt(idStr);

            try (Connection conn = DriverManager.getConnection(DB_URL);
                 PreparedStatement ps = conn.prepareStatement(
                         "DELETE FROM budget WHERE id=?")) {

                ps.setInt(1, id);
                int rows = ps.executeUpdate();
                System.out.println("DELETE rows deleted: " + rows);
            }

            send(exchange, "Budget Deleted");
        }

        private String read(HttpExchange ex) throws IOException {
            return new BufferedReader(new InputStreamReader(ex.getRequestBody()))
                    .lines().collect(Collectors.joining());
        }

        private void send(HttpExchange ex, String msg) throws IOException {
            ex.sendResponseHeaders(200, msg.length());
            OutputStream os = ex.getResponseBody();
            os.write(msg.getBytes());
            os.close();
        }

        private void sendJSON(HttpExchange ex, String json) throws IOException {
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, json.length());
            OutputStream os = ex.getResponseBody();
            os.write(json.getBytes());
            os.close();
        }

        private String get(String json, String key) {
            String pattern = "\"" + key + "\"\\s*:\\s*\"?([^\"\\s,}]+)\"?";
            java.util.regex.Matcher m =
                    java.util.regex.Pattern.compile(pattern).matcher(json);
            return m.find() ? m.group(1).trim() : "";
        }
    }
}