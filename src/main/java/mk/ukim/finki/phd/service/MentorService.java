package mk.ukim.finki.phd.service;

import mk.ukim.finki.phd.model.Application;
import mk.ukim.finki.phd.model.MentorConsent;

import java.util.List;

/**
 * The mentor's two use cases from the specification: "Преглед на кандидати за менторство"
 * and "Давање согласност за менторство" (Art. 31).
 */
public interface MentorService {

    /** Candidates who proposed this mentor. */
    List<Application> candidatesFor(String mentorUsername);

    List<MentorConsent> consentsFor(String mentorUsername);

    /**
     * Record consent. {@code stage} is INITIAL (при конкурирање) or FINAL (по прием).
     * One of each per application — the database enforces it.
     */
    void recordConsent(Long applicationId, String mentorUsername, String stage, boolean granted, String note);
}
