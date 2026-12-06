package com.demo.legalfirm.model.memorandums;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Defines the three memorandum states used by the demo.
 *
 * @file MemorandumStatus.java
 * @author James Brannan
 * @date 2026-12-05
 * @version 0.0.1-SNAPSHOT
 * @since 0.0.1-SNAPSHOT
 * @copyright Copyright (c) 2026 James Brannan.
 * @license MIT License. See LICENSE in the project root for the full terms.
 *          SPDX-License-Identifier: MIT
 */
public enum MemorandumStatus {
    NULL,
    REQUESTED,
    COMPLETED;

    private static final Logger LOGGER = LoggerFactory.getLogger(MemorandumStatus.class);

    static {
        LOGGER.trace("MemorandumStatus initialized with 3 constants");
    }
}
