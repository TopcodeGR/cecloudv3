package gr.cecloud.migration;

import com.mongodb.ConnectionString;
import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.Projections;
import com.mongodb.client.model.Sorts;
import org.bson.Document;

import java.util.ArrayList;
import java.util.List;

/** The two collections of the oldest CE Cloud that have a place in v3, oldest record first. */
public interface OldSource {

    List<Document> users();

    List<Document> machines();

    /**
     * Reads the live database; nothing but {@code find} is ever called on it. The old application stored
     * passwords as plain text: they are excluded from the query, so they never leave the old server.
     */
    static OldSource mongo(String uri) {
        try (MongoClient client = MongoClients.create(uri)) {
            MongoDatabase db = client.getDatabase(new ConnectionString(uri).getDatabase());
            List<Document> users = db.getCollection("Users").find()
                    .projection(Projections.exclude("password")).sort(Sorts.ascending("_id")).into(new ArrayList<>());
            List<Document> machines = db.getCollection("Machines").find()
                    .sort(Sorts.ascending("_id")).into(new ArrayList<>());
            return of(users, machines);
        }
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
