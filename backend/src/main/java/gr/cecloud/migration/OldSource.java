package gr.cecloud.migration;

import org.bson.Document;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The users and machines of the oldest CE Cloud, oldest record first. That application moved from MongoDB to
 * PostgreSQL (database {@code cecloud}) and kept its ids, so what was imported from MongoDB is recognised. The
 * records keep the nested shape they had there: a machine holds its files and serial numbers.
 */
public interface OldSource {

    List<Document> users();

    List<Document> machines();

    /**
     * Reads the live database over one connection that refuses to write, as of one moment. The password hashes
     * are never selected.
     */
    static OldSource postgres(String url, String username, String password) {
        try (Connection connection = LegacyImporter.source(url, username, password).getConnection()) {
            connection.setAutoCommit(false);
            connection.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
            JdbcClient db = JdbcClient.create(new SingleConnectionDataSource(connection, true));
            OldSource source = of(readUsers(db), readMachines(db));
            connection.rollback();
            return source;
        } catch (SQLException e) {
            throw new IllegalStateException("the old database cannot be read", e);
        }
    }

    private static List<Document> readUsers(JdbcClient db) {
        return db.sql("""
                select id, username, is_admin, bussines_name, afm, doi, address, phone, logo, signature
                from users order by id""").query((rs, n) -> new Document("_id", rs.getString("id"))
                .append("username", rs.getString("username"))
                .append("isAdmin", rs.getBoolean("is_admin"))
                .append("bussinesName", rs.getString("bussines_name"))
                .append("AFM", rs.getString("afm")).append("DOI", rs.getString("doi"))
                .append("address", rs.getString("address")).append("phone", rs.getString("phone"))
                .append("logo", rs.getString("logo")).append("signature", rs.getString("signature"))).list();
    }

    private static List<Document> readMachines(JdbcClient db) {
        Map<String, List<Document>> units = new HashMap<>();
        db.sql("""
                select id, machine_id, serial_number, declaration_issue_date, declaration_production_date,
                       declaration_production_manager, declaration_file_code
                from variable_files order by machine_id, position""").query(rs -> {
            Document declaration = new Document("issueDate", rs.getTimestamp("declaration_issue_date"))
                    .append("productionDate", rs.getTimestamp("declaration_production_date"))
                    .append("productionManager", rs.getString("declaration_production_manager"));
            units.computeIfAbsent(rs.getString("machine_id"), k -> new ArrayList<>())
                    .add(new Document("_id", rs.getString("id")).append("serialNumber", rs.getString("serial_number"))
                            .append("declarationOfCompliance", new Document("data", declaration)
                                    .append("fileCode", rs.getString("declaration_file_code"))));
        });
        // machine -> fixedFiles / manualFiles -> list name -> { links: [...] }
        Map<String, Document> files = new HashMap<>();
        db.sql("select machine_id, file_type, file_mode, url from machine_files order by id").query(rs -> {
            Document group = (Document) files.computeIfAbsent(rs.getString("machine_id"), k -> new Document())
                    .computeIfAbsent(rs.getString("file_type"), k -> new Document());
            Document list = (Document) group.computeIfAbsent(rs.getString("file_mode"),
                    k -> new Document("links", new ArrayList<Object>()));
            list.getList("links", Object.class).add(rs.getString("url"));
        });
        return db.sql("select id, user_id, name, type, standard, directive from machines order by id").query((rs, n) -> {
            String id = rs.getString("id");
            Document machine = new Document("_id", id).append("userID", rs.getString("user_id"))
                    .append("name", rs.getString("name")).append("type", rs.getString("type"))
                    .append("standard", rs.getString("standard")).append("directive", rs.getString("directive"))
                    .append("variableFiles", units.getOrDefault(id, List.of()));
            machine.putAll(files.getOrDefault(id, new Document()));
            return machine;
        }).list();
    }

    static OldSource of(List<Document> users, List<Document> machines) {
        return new OldSource() {
            public List<Document> users() {
                return users;
            }

            public List<Document> machines() {
                return machines;
            }
        };
    }
}
