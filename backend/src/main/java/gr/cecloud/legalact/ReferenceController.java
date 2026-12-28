package gr.cecloud.legalact;

import gr.cecloud.rules.RuleService;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/** Reference lists for forms, for any logged-in user. */
@RestController
@RequestMapping("/api")
@Transactional(readOnly = true)
public class ReferenceController {

    /** @param inForceToday whether a declaration template of this act is in force today (new declarations) */
    public record LegalActItem(String code, String name, String declarationKind, boolean inForceToday) {
    }

    private final LegalActRepository legalActs;
    private final RuleService rules;
    private final Clock clock;

    public ReferenceController(LegalActRepository legalActs, RuleService rules, Clock clock) {
        this.legalActs = legalActs;
        this.rules = rules;
        this.clock = clock;
    }

    @GetMapping("/legal-acts")
    public List<LegalActItem> legalActs() {
        LocalDate today = LocalDate.now(clock);
        return legalActs.findAllByOrderBySortOrder().stream()
                .map(a -> new LegalActItem(a.getCode(), a.getName(), a.getDeclarationKind(),
                        rules.hasTemplateInForce(a, today)))
                .toList();
    }
}
