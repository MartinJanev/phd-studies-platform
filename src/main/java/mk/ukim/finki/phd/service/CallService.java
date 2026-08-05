package mk.ukim.finki.phd.service;

import mk.ukim.finki.phd.model.Call;
import mk.ukim.finki.phd.model.CallStudyProgram;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Managing конкурси (spec: "Управување со конкурс" — creating one, configuring conditions,
 * criteria, free places and deadlines).
 *
 * <p>WHO OWNS THIS is genuinely ambiguous in the specification: the use-case list gives
 * "Креирање конкурс / Конфигурирање услови и критериуми / Управување со рокови" to the
 * КООРДИНАТОР, while workflow Фаза 1 says the СОВЕТ defines free mentors, additional
 * conditions and selection criteria. Both roles are therefore allowed here — see
 * SecurityConfig. Worth confirming with the professor; it costs one line to narrow.
 */
public interface CallService {

    List<Call> allCalls();

    Call call(Long id);

    List<CallStudyProgram> programmesOf(Long callId);

    /** Create a конкурс in DRAFT. Deadline order and the 5-month rule are DB-enforced. */
    Call createCall(String academicYear, String name, String nameEn, LocalDate teachingStartsOn,
                    Instant submissionDeadline, Instant preliminaryListDate, Instant appealDeadline,
                    Instant finalListDate, Instant enrollmentDeadline);

    /** Add a study programme to a конкурс with its places, tuition and thresholds. */
    void addProgramme(Long callId, Long studyProgramId, int availableSlots, BigDecimal tuitionAmount,
                      BigDecimal ectsMin, BigDecimal ectsMinIntegrated, BigDecimal gpaMin,
                      BigDecimal gpaMinException, String englishLevelMin);

    /** Publish it (Art. 20(4): at least 5 months before teaching starts — DB-enforced). */
    void publish(Long callId);
}
