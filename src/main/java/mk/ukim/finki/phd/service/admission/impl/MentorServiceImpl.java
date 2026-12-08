package mk.ukim.finki.phd.service.admission.impl;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.CallStudyProgramMentor;
import mk.ukim.finki.phd.model.common.Mentor;
import mk.ukim.finki.phd.model.admission.MentorConsent;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.ApplicationRepository;
import mk.ukim.finki.phd.repository.common.CallStudyProgramMentorRepository;
import mk.ukim.finki.phd.repository.admission.MentorConsentRepository;
import mk.ukim.finki.phd.repository.common.MentorRepository;
import mk.ukim.finki.phd.service.admission.MentorService;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;

@Service
public class MentorServiceImpl implements MentorService {

    /**
     * The statuses that take up a place. Mirrors the set in V3's capacity trigger — if one
     * changes, both change, or the screen and the database disagree about who is full.
     */
    private static final Set<String> OCCUPYING_STATUSES =
            Set.of("PRELIMINARY_ACCEPTED", "FINAL_ACCEPTED", "ENROLLED");

    private final ApplicationRepository applications;
    private final MentorConsentRepository consents;
    private final AppUserRepository users;
    private final MentorRepository mentors;
    private final CallStudyProgramMentorRepository accreditations;

    public MentorServiceImpl(ApplicationRepository applications, MentorConsentRepository consents,
                             AppUserRepository users, MentorRepository mentors,
                             CallStudyProgramMentorRepository accreditations) {
        this.applications = applications;
        this.consents = consents;
        this.users = users;
        this.mentors = mentors;
        this.accreditations = accreditations;
    }

    @Override
    @Transactional(readOnly = true)
    public List<AccreditedMentor> accreditedFor(Long callStudyProgramId) {
        return accreditations.findAccreditedFor(callStudyProgramId).stream()
                .map(a -> new AccreditedMentor(
                        a.getMentorId(),
                        a.getMentor().displayName(),
                        a.getSlots(),
                        placesTaken(callStudyProgramId, a.getMentorId())))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Mentor> availableToAccredit(Long callStudyProgramId) {
        Set<Long> already = Set.copyOf(accreditations.findAccreditedFor(callStudyProgramId).stream()
                .map(CallStudyProgramMentor::getMentorId)
                .toList());
        return mentors.findByActiveTrue().stream()
                .filter(m -> !already.contains(m.getId()))
                .toList();
    }

    @Override
    @Transactional
    public void accredit(Long callStudyProgramId, Long mentorId, int slots) {
        if (slots < 1) {
            // Also a DB rule (cspm_slots_ck), refused here so the screen can say why.
            throw new IllegalArgumentException("a mentor needs at least one place");
        }
        Mentor mentor = mentors.findById(mentorId)
                .orElseThrow(() -> new IllegalArgumentException("no mentor " + mentorId));
        if (!Boolean.TRUE.equals(mentor.getActive())) {
            throw new IllegalArgumentException("mentor " + mentorId + " is not active");
        }

        long taken = placesTaken(callStudyProgramId, mentorId);
        if (slots < taken) {
            throw new IllegalStateException(
                    "cannot cut " + mentor.displayName() + " to " + slots
                            + " place(s): " + taken + " already taken");
        }

        CallStudyProgramMentor accreditation = accreditations
                .findById(key(callStudyProgramId, mentorId))
                .orElseGet(() -> {
                    CallStudyProgramMentor fresh = new CallStudyProgramMentor();
                    fresh.setCallStudyProgramId(callStudyProgramId);
                    fresh.setMentorId(mentorId);
                    return fresh;
                });
        accreditation.setSlots(slots);
        accreditations.saveAndFlush(accreditation);
    }

    @Override
    @Transactional
    public void withdrawAccreditation(Long callStudyProgramId, Long mentorId) {
        long taken = placesTaken(callStudyProgramId, mentorId);
        if (taken > 0) {
            throw new IllegalStateException(
                    "cannot withdraw: " + taken + " candidate(s) are admitted under this mentor");
        }
        accreditations.deleteById(key(callStudyProgramId, mentorId));
    }

    private long placesTaken(Long callStudyProgramId, Long mentorId) {
        return applications.countByCallStudyProgramIdAndProposedMentorIdAndStatusIn(
                callStudyProgramId, mentorId, OCCUPYING_STATUSES);
    }

    private static CallStudyProgramMentor.Key key(Long callStudyProgramId, Long mentorId) {
        CallStudyProgramMentor.Key k = new CallStudyProgramMentor.Key();
        k.setCallStudyProgramId(callStudyProgramId);
        k.setMentorId(mentorId);
        return k;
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
        // Art. 31, V43: once a consent has had legal effect the decision is frozen — INITIAL
        // from admission to the прелиминарна листа on, FINAL from enrollment. A note may change.
        if (consent.getId() != null && consent.getGranted() != granted
                && tookEffect(stage, application.getStatus())) {
            throw new IllegalStateException("mentor.error.consent-frozen");
        }
        consent.setApplication(application);
        consent.setMentor(mentor);
        consent.setStage(stage);
        consent.setGranted(granted);
        consent.setNote(note);
        // One INITIAL and one FINAL per application — the DB unique constraint enforces it.
        consents.save(consent);
    }

    private static boolean tookEffect(String stage, String status) {
        return "INITIAL".equals(stage)
                ? Set.of("PRELIMINARY_ACCEPTED", "FINAL_ACCEPTED", "ENROLLED").contains(status)
                : "ENROLLED".equals(status);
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
