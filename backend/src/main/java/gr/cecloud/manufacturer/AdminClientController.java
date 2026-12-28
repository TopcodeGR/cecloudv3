package gr.cecloud.manufacturer;

import gr.cecloud.common.PageDto;
import gr.cecloud.manufacturer.ManufacturerDto.ClientRow;
import gr.cecloud.manufacturer.ManufacturerDto.Defaults;
import gr.cecloud.manufacturer.ManufacturerDto.Detail;
import gr.cecloud.manufacturer.ManufacturerDto.Save;
import gr.cecloud.manufacturer.ManufacturerService.ImageKind;
import gr.cecloud.user.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Administrator: client logins and business profiles (legacy admin-ui "Χρήστες"). */
@RestController
@RequestMapping("/api/admin")
public class AdminClientController {

    public record CreateUser(@NotBlank @Size(max = 250) String username, @NotBlank @Size(max = 200) String password,
                             Long manufacturerId) {
    }

    public record CreatedUser(Long id, String username) {
    }

    public record NewPassword(@NotBlank @Size(max = 200) String password) {
    }

    private final ManufacturerService service;
    private final UserService users;
    private final gr.cecloud.rules.RuleService rules;

    public AdminClientController(ManufacturerService service, UserService users, gr.cecloud.rules.RuleService rules) {
        this.rules = rules;
        this.service = service;
        this.users = users;
    }

    /** Every declaration field of any template version: the declaration-defaults form is generated from it. */
    @GetMapping("/declaration-fields")
    public java.util.Collection<gr.cecloud.rules.RuleFiles.FieldDef> declarationFields() {
        return rules.allFieldDefs().values();
    }

    @GetMapping("/clients")
    public PageDto<ClientRow> clients(@RequestParam(required = false) String q,
                                      @RequestParam(defaultValue = "0") @Min(0) int page,
                                      @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.clients(q, page, size);
    }

    @PostMapping("/users")
    public CreatedUser createUser(@Valid @RequestBody CreateUser body) {
        var u = users.create(body.username(), body.password(), body.manufacturerId());
        return new CreatedUser(u.getId(), u.getUsername());
    }

    @GetMapping("/users/{id}")
    public gr.cecloud.user.UserService.UserView user(@PathVariable long id) {
        return users.view(id, java.time.Instant.now());
    }

    @PutMapping("/users/{id}/password")
    public ResponseEntity<Void> resetPassword(@PathVariable long id, @Valid @RequestBody NewPassword body) {
        users.resetPassword(id, body.password());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable long id) {
        users.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/{id}/manufacturer")
    public Detail createProfile(@PathVariable long id, @Valid @RequestBody Save body) {
        return service.createForUser(id, body);
    }

    @GetMapping("/manufacturers/{id}")
    public Detail get(@PathVariable long id) {
        return service.get(id);
    }

    @PutMapping("/manufacturers/{id}")
    public Detail update(@PathVariable long id, @Valid @RequestBody Save body) {
        return service.update(id, body);
    }

    /** For a business without a login (otherwise delete the user, which deletes the business too). */
    @DeleteMapping("/manufacturers/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/manufacturers/{id}/declaration-defaults")
    public Defaults defaults(@PathVariable long id) {
        return service.getDefaults(id);
    }

    @PutMapping("/manufacturers/{id}/declaration-defaults")
    public Defaults saveDefaults(@PathVariable long id, @Valid @RequestBody Defaults body) {
        return service.saveDefaults(id, body);
    }

    @PutMapping(path = "/manufacturers/{id}/{kind:logo|signature}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Void> setImage(@PathVariable long id, @PathVariable String kind,
                                         @RequestPart("file") MultipartFile file) {
        service.setImage(id, kind(kind), file);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/manufacturers/{id}/{kind:logo|signature}")
    public ResponseEntity<Void> deleteImage(@PathVariable long id, @PathVariable String kind) {
        service.deleteImage(id, kind(kind));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/manufacturers/{id}/{kind:logo|signature}")
    public ResponseEntity<InputStreamResource> image(@PathVariable long id, @PathVariable String kind) {
        var img = service.image(id, kind(kind));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(img.contentType()))
                .cacheControl(CacheControl.noStore()).body(new InputStreamResource(img.content()));
    }

    private static ImageKind kind(String kind) {
        return "logo".equals(kind) ? ImageKind.LOGO : ImageKind.SIGNATURE;
    }
}
