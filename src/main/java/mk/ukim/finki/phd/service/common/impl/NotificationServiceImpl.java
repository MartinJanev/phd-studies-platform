package mk.ukim.finki.phd.service.common.impl;

import mk.ukim.finki.phd.model.common.AppUser;
import mk.ukim.finki.phd.model.common.InAppNotice;
import mk.ukim.finki.phd.model.common.NotificationOutbox;
import mk.ukim.finki.phd.repository.common.AppUserRepository;
import mk.ukim.finki.phd.repository.common.InAppNoticeRepository;
import mk.ukim.finki.phd.repository.common.NotificationOutboxRepository;
import mk.ukim.finki.phd.service.common.NotificationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class NotificationServiceImpl implements NotificationService {

    private final AppUserRepository users;
    private final InAppNoticeRepository notices;
    private final NotificationOutboxRepository outbox;
    private final Set<String> notMailed;

    public NotificationServiceImpl(AppUserRepository users, InAppNoticeRepository notices,
                                   NotificationOutboxRepository outbox,
                                   @Value("${phd.mail.disabled-templates:}") Set<String> notMailed) {
        this.users = users;
        this.notices = notices;
        this.outbox = outbox;
        this.notMailed = notMailed;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Result enqueue(Notification notification, Collection<? extends Recipient> recipients) {
        Map<Recipient, AppUser> resolved = resolve(recipients);

        // One account once, in the order first named.
        Map<Long, AppUser> accounts = new LinkedHashMap<>();
        List<Recipient> unreachable = new ArrayList<>();
        for (Recipient r : recipients) {
            AppUser u = resolved.get(r);
            if (u == null || !Boolean.TRUE.equals(u.getActive())) {
                if (!unreachable.contains(r)) unreachable.add(r);
            } else {
                accounts.putIfAbsent(u.getId(), u);
            }
        }

        List<InAppNotice> written = new ArrayList<>();
        List<NotificationOutbox> mails = new ArrayList<>();
        Set<String> addresses = new HashSet<>();
        boolean mailed = !notMailed.contains(notification.template());
        for (AppUser u : accounts.values()) {
            written.add(new InAppNotice(u, notification.template(), notification.params(),
                    notification.sourceType(), notification.sourceId()));
            if (!mailed) continue;
            // A blank address cannot be compared, so it is never a duplicate: its row is kept
            // and the dispatcher marks it NO_ADDRESS, which the coordinator's screen shows.
            String address = u.getEmail() == null ? "" : u.getEmail().strip().toLowerCase(Locale.ROOT);
            if (address.isEmpty() || addresses.add(address)) {
                mails.add(new NotificationOutbox(u, notification.template(), notification.params(),
                        notification.locale(), notification.sourceType(), notification.sourceId()));
            }
        }
        return new Result(notices.saveAll(written), outbox.saveAll(mails), List.copyOf(unreachable));
    }

    /** Each recipient's account, if it has one. Three queries at most, whatever the count. */
    private Map<Recipient, AppUser> resolve(Collection<? extends Recipient> recipients) {
        Set<Long> userIds = new HashSet<>(), candidateIds = new HashSet<>(), mentorIds = new HashSet<>();
        for (Recipient r : recipients) {
            if (r instanceof User u) userIds.add(u.appUserId());
            else if (r instanceof Candidate c) candidateIds.add(c.candidateId());
            else if (r instanceof Mentor m) mentorIds.add(m.mentorId());
        }
        Map<Long, AppUser> byId = userIds.isEmpty() ? Map.of()
                : index(users.findAllById(userIds), AppUser::getId);
        Map<Long, AppUser> byCandidate = candidateIds.isEmpty() ? Map.of()
                : index(users.findByCandidateIdIn(candidateIds), u -> u.getCandidate().getId());
        Map<Long, AppUser> byMentor = mentorIds.isEmpty() ? Map.of()
                : index(users.findByMentorIdIn(mentorIds), u -> u.getMentor().getId());

        Map<Recipient, AppUser> resolved = new HashMap<>();
        for (Recipient r : recipients) {
            AppUser u = r instanceof User x ? byId.get(x.appUserId())
                    : r instanceof Candidate x ? byCandidate.get(x.candidateId())
                    : r instanceof Mentor x ? byMentor.get(x.mentorId())
                    : null;
            if (u != null) resolved.put(r, u);
        }
        return resolved;
    }

    private static Map<Long, AppUser> index(List<AppUser> found, Function<AppUser, Long> key) {
        return found.stream().collect(Collectors.toMap(key, Function.identity()));
    }
}
