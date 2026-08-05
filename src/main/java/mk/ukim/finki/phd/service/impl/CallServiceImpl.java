package mk.ukim.finki.phd.service.impl;

import mk.ukim.finki.phd.model.Call;
import mk.ukim.finki.phd.model.CallStudyProgram;
import mk.ukim.finki.phd.repository.CallRepository;
import mk.ukim.finki.phd.repository.CallStudyProgramRepository;
import mk.ukim.finki.phd.repository.StudyProgramRepository;
import mk.ukim.finki.phd.service.CallService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Service
public class CallServiceImpl implements CallService {

    private final CallRepository calls;
    private final CallStudyProgramRepository callStudyPrograms;
    private final StudyProgramRepository studyPrograms;

    public CallServiceImpl(CallRepository calls, CallStudyProgramRepository callStudyPrograms,
                           StudyProgramRepository studyPrograms) {
        this.calls = calls;
        this.callStudyPrograms = callStudyPrograms;
        this.studyPrograms = studyPrograms;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Call> allCalls() {
        return calls.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public Call call(Long id) {
        return calls.findById(id).orElseThrow(() -> new IllegalArgumentException("no call " + id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<CallStudyProgram> programmesOf(Long callId) {
        return callStudyPrograms.findAllForDisplay().stream()
                .filter(csp -> csp.getCall().getId().equals(callId))
                .toList();
    }

    @Override
    @Transactional
    public Call createCall(String academicYear, String name, String nameEn, LocalDate teachingStartsOn,
                           Instant submissionDeadline, Instant preliminaryListDate, Instant appealDeadline,
                           Instant finalListDate, Instant enrollmentDeadline) {
        Call c = new Call();
        c.setAcademicYear(academicYear);
        c.setName(name);
        c.setNameEn(nameEn == null || nameEn.isBlank() ? name : nameEn);
        c.setStatus("DRAFT");            // published_on stays null while DRAFT (V1 shape rule)
        c.setTeachingStartsOn(teachingStartsOn);
        c.setSubmissionDeadline(submissionDeadline);
        c.setPreliminaryListDate(preliminaryListDate);
        c.setAppealDeadline(appealDeadline);
        c.setFinalListDate(finalListDate);
        c.setEnrollmentDeadline(enrollmentDeadline);
        // The database checks the academic-year format, that the deadlines are in order,
        // and that only one конкурс exists per year. Violations surface as an error here.
        return calls.saveAndFlush(c);
    }

    @Override
    @Transactional
    public void addProgramme(Long callId, Long studyProgramId, int availableSlots, BigDecimal tuitionAmount,
                             BigDecimal ectsMin, BigDecimal ectsMinIntegrated, BigDecimal gpaMin,
                             BigDecimal gpaMinException, String englishLevelMin) {
        CallStudyProgram csp = new CallStudyProgram();
        csp.setCall(call(callId));
        csp.setStudyProgram(studyPrograms.findById(studyProgramId)
                .orElseThrow(() -> new IllegalArgumentException("no study programme " + studyProgramId)));
        csp.setAvailableSlots(availableSlots);
        csp.setTuitionAmount(tuitionAmount);
        csp.setTuitionCurrency("MKD");
        csp.setEctsMin(ectsMin);
        csp.setEctsMinIntegrated(ectsMinIntegrated);
        csp.setGpaMin(gpaMin);
        // null means this programme grants no Art. 21 exception — the absence of a rule.
        csp.setGpaMinException(gpaMinException);
        csp.setEnglishLevelMin(englishLevelMin);
        callStudyPrograms.saveAndFlush(csp);
    }

    @Override
    @Transactional
    public void publish(Long callId) {
        Call c = call(callId);
        c.setStatus("PUBLISHED");
        c.setPublishedOn(LocalDate.now());
        // Art. 20(4): the DB refuses this if it is less than 5 months before teaching starts.
        calls.saveAndFlush(c);
    }
}
