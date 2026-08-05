package mk.ukim.finki.phd.service.impl;

import mk.ukim.finki.phd.model.AppUser;
import mk.ukim.finki.phd.model.Application;
import mk.ukim.finki.phd.model.Mentor;
import mk.ukim.finki.phd.model.MentorConsent;
import mk.ukim.finki.phd.repository.AppUserRepository;
import mk.ukim.finki.phd.repository.ApplicationRepository;
import mk.ukim.finki.phd.repository.MentorConsentRepository;
import mk.ukim.finki.phd.service.MentorService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class MentorServiceImpl implements MentorService {

    private final ApplicationRepository applications;
    private final MentorConsentRepository consents;
    private final AppUserRepository users;

    public MentorServiceImpl(ApplicationRepository applications, MentorConsentRepository consents,
                             AppUserRepository users) {
        this.applications = applications;
        this.consents = consents;
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Application> candidatesFor(String mentorUsername) {
        return applications.findByProposedMentor(requireMentor(mentorUsername).getId());
    }

    @Override
    @Transactional(readOnly = true)
    public List<MentorConsent> consentsFor(String mentorUsername) {
        Mentor mentor = requireMentor(mentorUsername);
        return applications.findByProposedMentor(mentor.getId()).stream()
                .flatMap(a -> consents.findByApplicationId(a.getId()).stream())
                .toList();
    }

    @Override
    @Transactional
    public void recordConsent(Long applicationId, String mentorUsername, String stage,
                              boolean granted, String note) {
        Mentor mentor = requireMentor(mentorUsername);
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new IllegalArgumentException("no application " + applicationId));

        // A mentor may only consent for a candidate who actually proposed them (Art. 31).
        if (!mentor.getId().equals(application.getProposedMentorId())) {
            throw new AccessDeniedException("this candidate did not propose you as mentor");
        }

        MentorConsent consent = consents.findByApplicationIdAndStage(applicationId, stage)
                .orElseGet(MentorConsent::new);
        consent.setApplication(application);
        consent.setMentor(mentor);
        consent.setStage(stage);
        consent.setGranted(granted);
        consent.setNote(note);
        // One INITIAL and one FINAL per application — the DB unique constraint enforces it.
        consents.save(consent);
    }

    private Mentor requireMentor(String username) {
        AppUser user = users.findByUsernameIgnoreCase(username)
                .orElseThrow(() -> new AccessDeniedException("no such user"));
        if (user.getMentor() == null) {
            throw new AccessDeniedException("this account is not linked to a mentor record");
        }
        return user.getMentor();
    }
}
