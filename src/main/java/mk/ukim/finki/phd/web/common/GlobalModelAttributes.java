package mk.ukim.finki.phd.web.common;

import mk.ukim.finki.phd.model.enumerations.ActorRole;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.service.enrollment.StudentRecordsService;
import mk.ukim.finki.phd.service.enrollment.StudentRecordsService.Studies;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.thymeleaf.context.LazyContextVariable;

import java.util.List;

/** Values every template can use — the role the user is acting as, and a student's own credits. */
@ControllerAdvice
public class GlobalModelAttributes {

    private final CurrentUser currentUser;
    /** A provider, so that a web-only test slice needs no records service. */
    private final ObjectProvider<StudentRecordsService> records;

    public GlobalModelAttributes(CurrentUser currentUser, ObjectProvider<StudentRecordsService> records) {
        this.currentUser = currentUser;
        this.records = records;
    }

    @ModelAttribute("actingRoleNow")
    public String actingRoleNow() {
        return currentUser.role().map(Enum::name).orElse(null);
    }

    /**
     * The student's own files, for the earned credits in the navigation bar. Empty for every other
     * role and for a candidate not enrolled yet. Lazy: a redirect or a download never runs the queries.
     */
    @ModelAttribute("navStudies")
    public LazyContextVariable<List<Studies>> navStudies() {
        return new LazyContextVariable<>() {
            @Override
            protected List<Studies> loadValue() {
                StudentRecordsService service = records.getIfAvailable();
                if (service == null || currentUser.role().filter(r -> r == ActorRole.CANDIDATE).isEmpty()) {
                    return List.of();
                }
                return currentUser.username().map(service::myStudies).orElseGet(List::of);
            }
        };
    }
}
