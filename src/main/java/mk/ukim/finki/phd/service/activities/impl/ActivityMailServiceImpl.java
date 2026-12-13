package mk.ukim.finki.phd.service.activities.impl;

import mk.ukim.finki.phd.model.activities.ActivityEvent;
import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.NotificationOutbox;
import mk.ukim.finki.phd.model.enrollment.DoctoralStudent;
import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.model.enumerations.StudentStatus;
import mk.ukim.finki.phd.repository.activities.ActivityEventRepository;
import mk.ukim.finki.phd.repository.activities.ActivitySubmissionRepository;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.MentorRepository;
import mk.ukim.finki.phd.repository.common.NotificationOutboxRepository;
import mk.ukim.finki.phd.repository.enrollment.DoctoralStudentRepository;
import mk.ukim.finki.phd.service.activities.ActivityMailService;
import mk.ukim.finki.phd.service.activities.ActivityNotifications;
import mk.ukim.finki.phd.service.common.ProgrammeAccess;
import mk.ukim.finki.phd.service.common.ProgrammeScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class ActivityMailServiceImpl implements ActivityMailService {

    private static final List<String> MOST_URGENT_FIRST = List.of(NotificationOutbox.FAILED,
            NotificationOutbox.NO_ADDRESS, NotificationOutbox.PENDING, NotificationOutbox.SENT);

    private final NotificationOutboxRepository outbox;
    private final ActivityEventRepository events;
    private final ActivitySubmissionRepository submissions;
    private final DoctoralStudentRepository students;
    private final MentorRepository mentors;
    private final AppUserRepository users;
    private final ProgrammeAccess programmeAccess;

    public ActivityMailServiceImpl(NotificationOutboxRepository outbox, ActivityEventRepository events,
                                   ActivitySubmissionRepository submissions, DoctoralStudentRepository students,
                                   MentorRepository mentors, AppUserRepository users,
                                   ProgrammeAccess programmeAccess) {
        this.outbox = outbox;
        this.events = events;
        this.submissions = submissions;
        this.students = students;
        this.mentors = mentors;
        this.users = users;
        this.programmeAccess = programmeAccess;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Delivery> deliveries(Long eventId, ActorRole role, String actorUser) {
        ActivityEvent event = events.findForDisplay(eventId)
                .orElseThrow(() -> new IllegalArgumentException("activities.error.noEvent"));
        programmeAccess.scopeOf(role, actorUser).require(event.getDefinition().getStudyProgram().getId());
        return Stream.concat(
                        outbox.findBySource(ActivityNotifications.EVENT, List.of(eventId)).stream(),
                        outbox.findBySource(ActivityNotifications.SUBMISSION, submissions.findIdsByEvent(eventId)).stream())
                .map(ActivityMailServiceImpl::delivery)
                .sorted(Comparator.comparingInt((Delivery d) -> MOST_URGENT_FIRST.indexOf(d.status()))
                        .thenComparing(Delivery::recipient))
                .toList();
    }

    private static Delivery delivery(NotificationOutbox m) {
        return new Delivery(m.getRecipient().getFullName(), m.getRecipientEmail(), m.getTemplate(), m.getStatus(),
                m.getAttempts(), m.getSentAt(),
                NotificationOutbox.PENDING.equals(m.getStatus()) ? m.getNextAttemptAt() : null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MentorWithoutAccount> mentorsWithoutAccount(ActorRole role, String actorUser) {
        ProgrammeScope scope = programmeAccess.scopeOf(role, actorUser);
        // The mentor the student was admitted under, as DoctoralStudentRepository.findForMentor reads it.
        Map<Long, List<DoctoralStudent>> byMentor = students.findAllForDisplay().stream()
                .filter(s -> !StudentStatus.ENDED.name().equals(s.getAcademicStatus()))
                .filter(s -> s.getApplication().getProposedMentorId() != null)
                .filter(s -> scope.covers(s.getApplication().getCallStudyProgram().getStudyProgram().getId()))
                .collect(Collectors.groupingBy(s -> s.getApplication().getProposedMentorId()));

        Map<Long, AppUser> accounts = users.findByMentorIdIn(byMentor.keySet()).stream()
                .collect(Collectors.toMap(u -> u.getMentor().getId(), u -> u));

        return mentors.findAllById(byMentor.keySet()).stream()
                .filter(m -> !accounts.containsKey(m.getId())
                        || !Boolean.TRUE.equals(accounts.get(m.getId()).getActive()))
                .sorted(Comparator.comparing(m -> m.getProfessor().getLastName() + " " + m.getProfessor().getFirstName()))
                .map(m -> new MentorWithoutAccount(m.displayName(), m.getEmail(), accounts.containsKey(m.getId()),
                        byMentor.get(m.getId()).stream().map(ActivityMailServiceImpl::label).toList()))
                .toList();
    }

    private static String label(DoctoralStudent s) {
        Application a = s.getApplication();
        return a.getCandidate().getFirstName() + " " + a.getCandidate().getLastName()
                + " (" + a.getCallStudyProgram().getStudyProgram().getCode() + ")";
    }
}
