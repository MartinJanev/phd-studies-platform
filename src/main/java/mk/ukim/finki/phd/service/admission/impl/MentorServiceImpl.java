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
     * Occupants of this programme still need their accreditation here. Shared quota and
     * display use the database count across all programmes of the call.
     */
    private static final Set<String> OCCUPYING_STATUSES =
            Set.of("PRELIMINARY_ACCEPTED", "FINAL_ACCEPTED", "ENROLLED");

    private final ApplicationRepository applications;
    private final MentorConsentRepository consents;
    private final AppUserRepository users;
    private final MentorRepository mentors;
    private final CallStudyProgramMentorRepository accreditations;
    private final mk.ukim.finki.phd.repository.common.CallStudyProgramRepository callStudyPrograms;

    /** Out of the procedure: the statuses that no longer hold a mentor on the list (V47). */
    private static final Set<String> NOT_PENDING = Set.of("DRAFT", "WITHDRAWN", "FINAL_REJECTED");

    public MentorServiceImpl(ApplicationRepository applications, MentorConsentRepository consents,
                             AppUserRepository users, MentorRepository mentors,
                             CallStudyProgramMentorRepository accreditations,
                             mk.ukim.finki.phd.repository.common.CallStudyProgramRepository callStudyPrograms) {
        this.callStudyPrograms = callStudyPrograms;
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
                        accreditations.occupiedPlaces(callStudyProgramId, a.getMentorId())))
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
                .filter(m -> m.getProfessor().mayMentor())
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
        // Art. 45(1), V57: also refused by call_study_program_mentor_eligibility_tg.
        if (!mentor.getProfessor().mayMentor()) {
            throw new IllegalArgumentException("mentor.error.notEligible");
        }

        callStudyPrograms.lockAdmissionCapacity(callStudyProgramId);
        var existing = accreditations.findById(key(callStudyProgramId, mentorId));
        // Art. 46(2), V47: a mentor or a place is added only within the рок за пријавување.
        boolean adds = existing.map(a -> slots > a.getSlots()).orElse(true);
        if (adds && listClosed(callStudyProgramId)) {
            throw new IllegalStateException("mentor.error.listClosed");
        }

        if (existing.isPresent()) {
            if (slots < existing.get().getSlots()) {
                long taken = accreditations.occupiedPlaces(callStudyProgramId, mentorId);
                if (slots < taken) {
                    throw new IllegalStateException(
                            "cannot cut " + mentor.displayName() + " to " + slots
                                    + " place(s): " + taken + " already taken");
                }
            }
            accreditations.updateCallQuota(callStudyProgramId, mentorId, slots);
            return;
        }

        Integer sharedQuota = accreditations.existingCallQuota(callStudyProgramId, mentorId);
        if (sharedQuota != null && sharedQuota != slots) {
            throw new IllegalArgumentException("mentor.error.quotaMismatch");
        }
        CallStudyProgramMentor accreditation = new CallStudyProgramMentor();
        accreditation.setCallStudyProgramId(callStudyProgramId);
        accreditation.setMentorId(mentorId);
        accreditation.setSlots(slots);
        accreditations.saveAndFlush(accreditation);
    }

    @Override
    @Transactional
    public void withdrawAccreditation(Long callStudyProgramId, Long mentorId) {
        callStudyPrograms.lockAdmissionCapacity(callStudyProgramId);
        long taken = applications.countByCallStudyProgramIdAndProposedMentorIdAndStatusIn(
                callStudyProgramId, mentorId, OCCUPYING_STATUSES);
        if (taken > 0) {
            throw new IllegalStateException(
                    "cannot withdraw: " + taken + " candidate(s) are admitted under this mentor");
        }
        // Art. 46, V47: nor while a candidate still in the procedure proposes this mentor.
        if (applications.countByCallStudyProgramIdAndProposedMentorIdAndStatusNotIn(
                callStudyProgramId, mentorId, NOT_PENDING) > 0) {
            throw new IllegalStateException("mentor.error.proposedByPending");
        }
        accreditations.deleteById(key(callStudyProgramId, mentorId));
    }

    @Override
    @Transactional
    public void confirmMentorList(Long callStudyProgramId, String boardUsername) {
        if (callStudyPrograms.confirmMentorList(callStudyProgramId, java.time.Instant.now(), boardUsername) == 0) {
            throw new IllegalArgumentException("no programme " + callStudyProgramId);
        }
    }

    private boolean listClosed(Long callStudyProgramId) {
        var call = callStudyPrograms.findById(callStudyProgramId)
                .orElseThrow(() -> new IllegalArgumentException("no programme " + callStudyProgramId))
                .getCall();
        return !"DRAFT".equals(call.getStatus()) && java.time.Instant.now().isAfter(call.getSubmissionDeadline());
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
