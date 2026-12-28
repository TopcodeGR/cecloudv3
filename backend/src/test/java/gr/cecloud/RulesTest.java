package gr.cecloud;

import gr.cecloud.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** The rule files are loaded as versioned data with their content hash. */
class RulesTest extends IntegrationTest {

    @Test
    void ruleFilesAreLoaded() {
        assertThat(jdbc.sql("select count(*) from legal_act").query(Long.class).single()).isEqualTo(10);
        assertThat(jdbc.sql("select count(*) from declaration_template").query(Long.class).single()).isEqualTo(10);
        assertThat(jdbc.sql("select count(*) from declaration_template where content_hash ~ '^[0-9a-f]{64}$'")
                .query(Long.class).single()).isEqualTo(10);
        assertThat(jdbc.sql("select count(*) from dossier_structure").query(Long.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("select count(*) from document_category").query(Long.class).single()).isEqualTo(28);
        assertThat(jdbc.sql("select count(*) from document_category where is_public").query(Long.class).single())
                .isEqualTo(4);
        assertThat(jdbc.sql("""
                select t.valid_to::text from declaration_template t join legal_act a on a.id = t.legal_act_id
                where a.code = 'MD_2006_42'""").query(String.class).single()).isEqualTo("2027-01-19");
    }

    @Test
    void legalActsSayWhetherNewDeclarationsArePossible() {
        var acts = expect(200, admin().get("/api/legal-acts")).json();
        assertThat(acts.size()).isEqualTo(10);
        assertThat(acts.get(0).get("code").asString()).isEqualTo("MR_2023_1230");
    }
}
