package mk.ukim.finki.phd.service.activities;

import mk.ukim.finki.phd.repository.activities.PreparationRepository;
import mk.ukim.finki.phd.repository.activities.PreparationRepository.Material;
import mk.ukim.finki.phd.repository.activities.PreparationRepository.Recipient;
import mk.ukim.finki.phd.service.common.DocumentStorage;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class PreparationService {
    private final PreparationRepository materials;
    private final DocumentStorage storage;

    public PreparationService(PreparationRepository materials, DocumentStorage storage) {
        this.materials = materials;
        this.storage = storage;
    }

    public List<Recipient> recipients(String username) {
        return materials.recipients(username);
    }

    public List<Material> visible(String username) {
        return materials.visible(username);
    }

    @Transactional
    public void share(String username, long studentId, long mentorId, MultipartFile file) {
        Recipient recipient = recipients(username).stream()
                .filter(r -> r.studentId() == studentId && r.mentorId() == mentorId)
                .findFirst().orElseThrow(() -> new IllegalStateException("constraint.preparation_share_tg"));
        String name = StringUtils.getFilename(StringUtils.cleanPath(file.getOriginalFilename()));
        if (file.isEmpty() || !StringUtils.hasText(name) || name.length() > 512
                || name.chars().anyMatch(Character::isISOControl) || file.getContentType() == null
                || !Set.of("application/pdf", "image/png", "image/jpeg").contains(file.getContentType())) {
            throw new IllegalArgumentException("prep.invalidFile");
        }
        materials.share(recipient, username, name, file.getContentType(), storage.store(file));
    }

    public ActivitySubmissionService.Download download(String username, long id) {
        Material m = materials.visible(username, id)
                .orElseThrow(() -> new AccessDeniedException("Material not shared with this account"));
        return new ActivitySubmissionService.Download(m.fileName(), m.contentType(), storage.read(m.storageRef()));
    }
}
