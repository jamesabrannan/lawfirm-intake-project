package com.demo.legalfirm.service;

import com.demo.legalfirm.model.memorandums.MemorandumStatus;

import com.demo.legalfirm.logging.LogSummary;
import com.demo.legalfirm.model.caseinputs.details.CaseDetails;
import com.demo.legalfirm.model.memorandums.MemorandumPreparationResponse;
import com.demo.legalfirm.model.memorandums.MemorandumPreparationResult;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.validation.annotation.Validated;

import java.util.ArrayList;
import java.util.List;

/**
 * Selects current-user work and synchronously invokes preparation for each memorandum.
 *
 * @file MemorandumProcessingService.java
 * @author James Brannan
 * @date 2026-11-22
 * @version 0.0.1-SNAPSHOT
 * @since 0.0.1-SNAPSHOT
 * @copyright Copyright (c) 2026 James Brannan.
 * @license MIT License. See LICENSE in the project root for full terms. SPDX-License-Identifier:
 *     MIT
 */
@Service
@Validated
public class MemorandumProcessingService {
    private static final Logger LOGGER = LoggerFactory.getLogger(MemorandumProcessingService.class);

    private final MemorandumWorkService workService;
    private final MemorandumPreparationService preparationService;

    public MemorandumProcessingService(
            MemorandumWorkService workService, MemorandumPreparationService preparationService) {
        LOGGER.trace(
                "MemorandumProcessingService(workService={}, preparationService={}) entered",
                LogSummary.describe(workService),
                LogSummary.describe(preparationService));
        try {
            this.workService = workService;
            this.preparationService = preparationService;
            LOGGER.trace("MemorandumProcessingService completed");
        } catch (Exception loggingFailure) {
            LOGGER.trace(
                    "MemorandumProcessingService exited exceptionally; type={}",
                    loggingFailure.getClass().getSimpleName());
            throw loggingFailure;
        }
    }

    
    
    @PreAuthorize("isAuthenticated() and hasAuthority('MEMORANDUM_PREPARER')")
    public MemorandumPreparationResponse prepareForParticularIntake(
            @NotBlank(message = "A-Number is required and must use the format A123-456-789")
            @Pattern(
                    regexp = "A[0-9]{3}-[0-9]{3}-[0-9]{3}",
                    message = "A-Number must use the format A123-456-789")
            String a_number) {

        CaseDetails details = workService.findByA_Number(a_number);
        List<MemorandumPreparationResult> results = new ArrayList<>();
        MemorandumStatus resultStatus;

        if (details.getMemorandumStatus() == MemorandumStatus.COMPLETED) {
            resultStatus = MemorandumStatus.COMPLETED;
        } else if (details.getMemorandumStatus() == MemorandumStatus.REQUESTED) {
            preparationService.prepare(details);
            resultStatus = MemorandumStatus.COMPLETED;
        } else {
            throw new IllegalStateException("Memorandum is not requested or completed");
        }

        results.add(
                new MemorandumPreparationResult(
                        details.getMemorandumId(),
                        details.getIntake().getIntakeId(),
                        resultStatus,
                        details.getMemorandumFilename()));

        return new MemorandumPreparationResponse("completed", results);
    }
    
    /**
     * Demo simplification: process on the request thread, with no background queue. Return the
     * summary only after every selected memorandum has been prepared. An exception stops the loop
     * and propagates rather than reporting false success.
     */
    @PreAuthorize("isAuthenticated() and hasAuthority('MEMORANDUM_PREPARER')")
    public MemorandumPreparationResponse prepareForCurrentStaff() {
        LOGGER.debug("prepareForCurrentStaff() entered");
        try {
            List<CaseDetails> cases = workService.findRequestedForCurrentStaff();
            LOGGER.info("Selected {} requested memorandums for current staff", cases.size());
            List<MemorandumPreparationResult> results = new ArrayList<>();
            for (CaseDetails details : cases) {
                LOGGER.info(
                        "Starting memorandum preparation; memorandumId={}",
                        details.getMemorandumId());
                preparationService.prepare(details);
                LOGGER.info(
                        "Completed memorandum preparation; memorandumId={}",
                        details.getMemorandumId());
                results.add(
                        new MemorandumPreparationResult(
                                details.getMemorandumId(),
                                details.getIntake().getIntakeId(),
                                MemorandumStatus.COMPLETED,
                                details.getMemorandumFilename()));
            }

            LOGGER.info("Preparation request completed; createdCount={}", results.size());
            var loggedResult =
                    new MemorandumPreparationResponse(
                            results.isEmpty() ? "no_work" : "completed", results);
            LOGGER.debug("prepareForCurrentStaff returning {}", LogSummary.describe(loggedResult));
            return loggedResult;

        } catch (Exception loggingFailure) {
            LOGGER.error(
                    "Preparation request failed; type={}",
                    loggingFailure.getClass().getSimpleName());
            throw loggingFailure;
        }
    }
}
