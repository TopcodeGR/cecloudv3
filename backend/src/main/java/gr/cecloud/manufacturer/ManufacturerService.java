package gr.cecloud.manufacturer;

import gr.cecloud.common.Errors;
import gr.cecloud.common.Json;
import gr.cecloud.common.PageDto;
import gr.cecloud.config.AppProperties;
import gr.cecloud.manufacturer.ManufacturerDto.ClientRow;
import gr.cecloud.manufacturer.ManufacturerDto.Defaults;
import gr.cecloud.manufacturer.ManufacturerDto.Detail;
import gr.cecloud.manufacturer.ManufacturerDto.Save;
import gr.cecloud.rules.FieldType;
import gr.cecloud.rules.RuleService;
import gr.cecloud.storage.BlobStorage;
import gr.cecloud.storage.TransactionalBlobs;
import gr.cecloud.storage.Uploads;
import gr.cecloud.user.AppUser;
import gr.cecloud.user.AppUserRepository;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
@Transactional
public class ManufacturerService {

    public enum ImageKind { LOGO, SIGNATURE }

    public record StoredImage(String contentType, InputStream content) {
    }

    private final ManufacturerRepository manufacturers;
    private final DeclarationDefaultsRepository defaults;
    private final AppUserRepository users;
    private final JdbcClient jdbc;
    private final Json json;
    private final RuleService rules;
    private final List<FieldType> fieldTypes;
    private final BlobStorage storage;
    private final TransactionalBlobs blobs;
    private final AppProperties props;
    private final Clock clock;

    public ManufacturerService(ManufacturerRepository manufacturers, DeclarationDefaultsRepository defaults,
                               AppUserRepository users, JdbcClient jdbc, Json json, RuleService rules,
                               List<FieldType> fieldTypes, BlobStorage storage, TransactionalBlobs blobs,
                               AppProperties props, Clock clock) {
        this.manufacturers = manufacturers;
        this.defaults = defaults;
        this.users = users;
        this.jdbc = jdbc;
        this.json = json;
        this.rules = rules;
        this.fieldTypes = fieldTypes;
        this.storage = storage;
        this.blobs = blobs;
        this.props = props;
        this.clock = clock;
    }

    // ------------------------------------------------------------------------------------------ client list

    /** Client logins and business profiles, searched by username, business name or VAT number. */
    @Transactional(readOnly = true)
    public PageDto<ClientRow> clients(String q, int page, int size) {
        String search = q == null || q.isBlank() ? null : "%" + q.trim().toLowerCase(Locale.ROOT) + "%";
        String from = """
                from (select u.id as user_id, u.username, u.locked_until, m.id as manufacturer_id,
                             m.business_name, m.vat_number, m.terms_accepted
                        from app_user u left join manufacturer m on m.id = u.manufacturer_id
                       where u.role = 'MANUFACTURER'
                      union all
                      select null, null, null, m.id, m.business_name, m.vat_number, m.terms_accepted
                        from manufacturer m
                       where not exists (select 1 from app_user u where u.manufacturer_id = m.id)) c
                """ + (search == null ? "" : """
                 where lower(coalesce(c.username, '')) like :q or lower(coalesce(c.business_name, '')) like :q
                    or lower(coalesce(c.vat_number, '')) like :q
                """);
        var countSpec = jdbc.sql("select count(*) " + from);
        var listSpec = jdbc.sql("""
                select c.*, (select count(*) from product p where p.manufacturer_id = c.manufacturer_id) as products
                """ + from + " order by lower(coalesce(c.business_name, c.username)) limit :limit offset :offset")
                .param("limit", size).param("offset", (long) page * size);
        if (search != null) {
            countSpec = countSpec.param("q", search);
            listSpec = listSpec.param("q", search);
        }
        long total = countSpec.query(Long.class).single();
        var now = clock.instant();
        List<ClientRow> rows = listSpec.query((rs, i) -> {
            var lockedUntil = rs.getTimestamp("locked_until");
            return new ClientRow(
                    (Long) rs.getObject("user_id"), rs.getString("username"),
                    lockedUntil != null && lockedUntil.toInstant().isAfter(now),
                    (Long) rs.getObject("manufacturer_id"), rs.getString("business_name"),
                    rs.getString("vat_number"), (Boolean) rs.getObject("terms_accepted"), rs.getLong("products"));
        }).list();
        return new PageDto<>(rows, total, page, size);
    }

    // ------------------------------------------------------------------------------------------ profile

    @Transactional(readOnly = true)
    public Detail get(long id) {
        Manufacturer m = load(id);
        var user = users.findByManufacturerId(id);
        return ManufacturerDto.detail(m, user.map(AppUser::getId).orElse(null),
                user.map(AppUser::getUsername).orElse(null));
    }

    /** Creates the business profile of a client login that has none (legacy: account created after the user). */
    public Detail createForUser(long userId, Save body) {
        AppUser user = users.findById(userId).orElseThrow(Errors::notFound);
        if (user.isAdmin()) {
            throw Errors.rule("user.notManufacturer");
        }
        if (user.getManufacturerId() != null) {
            throw Errors.rule("user.hasManufacturer");
        }
        Manufacturer m = new Manufacturer(body.businessName().trim());
        apply(m, body);
        m = manufacturers.save(m);
        user.setManufacturerId(m.getId());
        // Legacy: an account created by the administrator starts with the terms accepted.
        m.acceptTerms(clock.instant());
        return ManufacturerDto.detail(m, user.getId(), user.getUsername());
    }

    public Detail update(long id, Save body) {
        Manufacturer m = load(id);
        apply(m, body);
        return get(id);
    }

    private static void apply(Manufacturer m, Save b) {
        m.updateProfile(b.businessName().trim(), nz(b.vatNumber()), nz(b.taxOffice()), nz(b.country()),
                nz(b.city()), nz(b.postalCode()), nz(b.street()), nz(b.streetNumber()), nz(b.phone()), b.language());
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    // ------------------------------------------------------------------------------------------ images

    public void setImage(long id, ImageKind kind, MultipartFile file) {
        Manufacturer m = load(id);
        String contentType = Uploads.requireImage(file, props.files().maxImageSize());
        String key = "manufacturers/" + id + "/" + kind.name().toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID();
        try (InputStream in = file.getInputStream()) {
            blobs.put(key, in, file.getSize(), contentType);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        String old = kind == ImageKind.LOGO ? m.getLogoKey() : m.getSignatureKey();
        if (kind == ImageKind.LOGO) {
            m.setLogo(key, contentType);
        } else {
            m.setSignature(key, contentType);
        }
        blobs.deleteAfterCommit(old);
    }

    public void deleteImage(long id, ImageKind kind) {
        Manufacturer m = load(id);
        if (kind == ImageKind.LOGO) {
            blobs.deleteAfterCommit(m.getLogoKey());
            m.setLogo(null, null);
        } else {
            blobs.deleteAfterCommit(m.getSignatureKey());
            m.setSignature(null, null);
        }
    }

    @Transactional(readOnly = true)
    public StoredImage image(long id, ImageKind kind) {
        Manufacturer m = load(id);
        String key = kind == ImageKind.LOGO ? m.getLogoKey() : m.getSignatureKey();
        String type = kind == ImageKind.LOGO ? m.getLogoContentType() : m.getSignatureContentType();
        if (key == null) {
            throw Errors.notFound();
        }
        return new StoredImage(type, storage.get(key).orElseThrow(Errors::notFound));
    }

    // ------------------------------------------------------------------------------------------ defaults

    @Transactional(readOnly = true)
    public Defaults getDefaults(long id) {
        load(id);
        return defaults.findById(id)
                .map(d -> new Defaults(d.getSignaturePlace(), json.toStringMap(d.getFields())))
                .orElse(new Defaults(null, Map.of()));
    }

    public Defaults saveDefaults(long id, Defaults body) {
        load(id);
        Map<String, String> clean = new LinkedHashMap<>();
        var known = rules.allFieldDefs();
        if (body.fields() != null) {
            body.fields().forEach((code, value) -> {
                var def = known.get(code);
                if (def == null) {
                    throw Errors.rule("error.validation");
                }
                String v = value == null || value.isBlank() ? null : value.trim();
                String err = fieldTypes.stream().filter(t -> t.type().equals(def.type())).findFirst()
                        .map(t -> t.validate(v, new gr.cecloud.rules.RuleFiles.FieldDef(def.code(), def.type(),
                                def.maxLength(), false, def.label())))
                        .orElse(null);
                if (err != null) {
                    throw Errors.rule(err);
                }
                if (v != null) {
                    clean.put(code, v);
                }
            });
        }
        DeclarationDefaults d = defaults.findById(id).orElseGet(() -> new DeclarationDefaults(id));
        d.setSignaturePlace(body.signaturePlace() == null || body.signaturePlace().isBlank() ? null
                : body.signaturePlace().trim());
        d.setFields(json.write(clean));
        defaults.save(d);
        return new Defaults(d.getSignaturePlace(), clean);
    }

    // ------------------------------------------------------------------------------------------ delete

    /**
     * Deletes a business with everything under it (products, units, declarations, documents, images) and its
     * login, in one transaction. Stored files are removed after the commit.
     */
    public void delete(long id) {
        Manufacturer m = load(id);
        List<String> keys = new ArrayList<>(jdbc.sql("""
                select d.storage_key from technical_document d join product p on p.id = d.product_id
                 where p.manufacturer_id = :id""").param("id", id).query(String.class).list());
        if (m.getLogoKey() != null) {
            keys.add(m.getLogoKey());
        }
        if (m.getSignatureKey() != null) {
            keys.add(m.getSignatureKey());
        }
        manufacturers.delete(m);
        blobs.deleteAfterCommit(keys);
    }

    Manufacturer load(long id) {
        return manufacturers.findById(id).orElseThrow(Errors::notFound);
    }
}
