package mk.ukim.finki.phd.web.admission.appeals;

import mk.ukim.finki.phd.config.SecurityConfig;
import mk.ukim.finki.phd.model.admission.Appeal;
import mk.ukim.finki.phd.model.common.Application;
import mk.ukim.finki.phd.model.common.Call;
import mk.ukim.finki.phd.model.common.CallStudyProgram;
import mk.ukim.finki.phd.model.common.Candidate;
import mk.ukim.finki.phd.model.common.StudyProgram;
import mk.ukim.finki.phd.repository.admission.MentorConsentRepository;
import mk.ukim.finki.phd.service.admission.AppealService;
import mk.ukim.finki.phd.service.common.CurrentUser;
import mk.ukim.finki.phd.web.admission.appeals.AppealController;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.view;

/** Renders the совет's two приговор screens with the real templates and message bundle. */
@WebMvcTest(AppealController.class)
@Import(SecurityConfig.class)
@WithMockUser(username = "sovet", roles = "SP_COUNCIL")
class AppealControllerTest {

    @Autowired MockMvc mvc;

    @MockBean CurrentUser currentUser;
    @MockBean AppealService appeals;
    @MockBean MentorConsentRepository mentorConsents;

    @BeforeEach
    void stubs() {
        given(currentUser.requireUsername()).willReturn("sovet");
        given(appeals.evidenceFor(1L)).willReturn(List.of());
    }

    private Appeal appeal(String decision) {
        StudyProgram sp = new StudyProgram();
        sp.setCode("INF");
        sp.setName("Информатика");

        Call call = new Call();
        call.setAcademicYear("2030/2031");
        call.setAppealDeadline(Instant.parse("2030-05-25T21:59:00Z"));
        call.setAppealDecisionDeadline(Instant.parse("2030-06-05T21:59:00Z"));
        call.setFinalListDate(Instant.parse("2030-06-10T21:59:00Z"));

        CallStudyProgram csp = new CallStudyProgram();
        csp.setCall(call);
        csp.setStudyProgram(sp);

        Candidate candidate = new Candidate();
        candidate.setFirstName("Ана");
        candidate.setLastName("Стојанова");

        Application application = new Application();
        application.setId(1L);
        application.setApplicationCode("INF-2030-ABCDEF");
        application.setStatus("APPEAL_SUBMITTED");
        application.setCallStudyProgram(csp);
        application.setCandidate(candidate);

        Appeal appeal = new Appeal();
        appeal.setId(1L);
        appeal.setApplication(application);
        appeal.setAppealTypeCode("ELIGIBILITY");
        appeal.setPreliminaryStatus("PRELIMINARY_REJECTED");
        appeal.setRationale("Просекот е пресметан погрешно.");
        appeal.setSubmittedAt(Instant.parse("2030-05-20T10:00:00Z"));
        if (decision != null) {
            appeal.setDecision(decision);
            appeal.setDecisionRationale("Приговорот е неоснован.");
            appeal.setDecidedBy("sovet");
            appeal.setDecidedAt(Instant.parse("2030-06-01T10:00:00Z"));
        }
        return appeal;
    }

    @Test
    void the_inbox_lists_appeals_waiting_for_a_ruling() throws Exception {
        given(appeals.awaitingDecision()).willReturn(List.of(appeal(null)));
        given(appeals.evidenceCounts()).willReturn(Map.of(1L, 2L));

        mvc.perform(get("/appeals"))
                .andExpect(status().isOk())
                .andExpect(view().name("appeals/inbox"))
                .andExpect(content().string(containsString("INF-2030-ABCDEF")))
                .andExpect(content().string(containsString("Ана Стојанова")))
                .andExpect(content().string(containsString("Исполнетост на условите")))
                // T4.4 asks for the образложение and the прилози on the inbox itself
                .andExpect(content().string(containsString("Просекот е пресметан погрешно.")))
                .andExpect(content().string(containsString("<td>2</td>")));
    }

    // ---- TX.20: the рок за одлучување по приговори (Art. 30) -------------------

    @Test
    void each_appeal_shows_the_deadline_for_deciding_it_and_is_not_flagged_before_it() throws Exception {
        given(appeals.awaitingDecision()).willReturn(List.of(appeal(null)));
        given(appeals.evidenceCounts()).willReturn(Map.of());

        mvc.perform(get("/appeals"))
                .andExpect(content().string(containsString("Рок за одлучување по приговори")))
                .andExpect(content().string(containsString("05.06.2030")))
                .andExpect(content().string(not(containsString("рокот помина"))));
    }

    @Test
    void an_appeal_past_its_decision_deadline_is_flagged_but_still_listed() throws Exception {
        Appeal late = appeal(null);
        late.getApplication().getCallStudyProgram().getCall()
                .setAppealDecisionDeadline(Instant.parse("2020-06-05T21:59:00Z"));
        given(appeals.awaitingDecision()).willReturn(List.of(late));
        given(appeals.evidenceCounts()).willReturn(Map.of());

        mvc.perform(get("/appeals"))
                .andExpect(content().string(containsString("INF-2030-ABCDEF")))
                .andExpect(content().string(containsString("рокот помина")));
    }

    /** A конкурс from before V41 states none: the конечна листа is the deadline shown. */
    @Test
    void without_a_stated_deadline_the_final_list_date_is_shown() throws Exception {
        Appeal legacy = appeal(null);
        legacy.getApplication().getCallStudyProgram().getCall().setAppealDecisionDeadline(null);
        given(appeals.awaitingDecision()).willReturn(List.of(legacy));
        given(appeals.evidenceCounts()).willReturn(Map.of());

        mvc.perform(get("/appeals"))
                .andExpect(content().string(containsString("10.06.2030")));
    }

    @Test
    void an_appeal_past_the_decision_deadline_is_flagged() throws Exception {
        // Art. 30: the конкурс sets a рок for deciding приговори. Deciding late stays possible
        // (refusing would strand the appeal), but the совет sees that it is late (RC.9).
        Appeal late = appeal(null);
        late.getApplication().getCallStudyProgram().getCall()
                .setAppealDecisionDeadline(Instant.parse("2020-06-01T21:59:00Z"));
        given(appeals.awaitingDecision()).willReturn(List.of(late));
        given(appeals.evidenceCounts()).willReturn(Map.of());

        mvc.perform(get("/appeals"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("01.06.2020")))
                .andExpect(content().string(containsString("class=\"overdue\"")));
    }

    @Test
    void an_appeal_within_its_decision_deadline_is_not() throws Exception {
        Appeal onTime = appeal(null);
        onTime.getApplication().getCallStudyProgram().getCall()
                .setAppealDecisionDeadline(Instant.parse("2098-06-01T21:59:00Z"));
        given(appeals.awaitingDecision()).willReturn(List.of(onTime));
        given(appeals.evidenceCounts()).willReturn(Map.of());

        mvc.perform(get("/appeals"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("class=\"overdue\""))));
    }

    @Test
    void an_appeal_with_no_evidence_shows_zero_rather_than_a_blank() throws Exception {
        given(appeals.awaitingDecision()).willReturn(List.of(appeal(null)));
        given(appeals.evidenceCounts()).willReturn(Map.of());

        mvc.perform(get("/appeals"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("<td>0</td>")));
    }

    @Test
    void the_decide_screen_offers_both_rulings_and_flags_a_missing_consent() throws Exception {
        given(appeals.forDecision(1L)).willReturn(appeal(null));

        mvc.perform(get("/appeals/1"))
                .andExpect(status().isOk())
                .andExpect(view().name("appeals/decide"))
                .andExpect(content().string(containsString("Прифати го приговорот")))
                .andExpect(content().string(containsString("Одбиј го приговорот")))
                .andExpect(content().string(containsString("Просекот е пресметан погрешно.")))
                // Art. 31: no consent on record, so acceptance would be refused by V3
                .andExpect(content().string(containsString("Нема согласност")));
    }

    @Test
    void a_decided_appeal_shows_the_ruling_and_offers_nothing() throws Exception {
        given(appeals.forDecision(1L)).willReturn(appeal("REJECTED"));

        mvc.perform(get("/appeals/1"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Приговорот е неоснован.")))
                .andExpect(content().string(containsString("конечна")))
                .andExpect(content().string(not(containsString("Прифати го приговорот"))));
    }
}
