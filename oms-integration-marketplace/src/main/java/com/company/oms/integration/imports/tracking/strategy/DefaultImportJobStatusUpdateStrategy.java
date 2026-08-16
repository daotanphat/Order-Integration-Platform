package com.company.oms.integration.imports.tracking.strategy;

import com.company.oms.integration.imports.tracking.domain.ImportJobTrackingStatus;
import com.company.oms.integration.imports.tracking.exception.InvalidImportJobStatusTransitionException;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Component;

@Component
public class DefaultImportJobStatusUpdateStrategy implements ImportJobStatusUpdateStrategy {

    private static final Set<ImportJobTrackingStatus> TERMINAL_STATUSES = EnumSet.of(
            ImportJobTrackingStatus.SUCCESS);

    private static final Map<ImportJobTrackingStatus, Set<ImportJobTrackingStatus>> ALLOWED_TRANSITIONS =
            buildAllowedTransitions();

    @Override
    public void validateTransition(ImportJobTrackingStatus current, ImportJobTrackingStatus target) {
        if (current == target) {
            return;
        }
        if (isTerminal(current)) {
            throw new InvalidImportJobStatusTransitionException(current, target);
        }
        Set<ImportJobTrackingStatus> allowed = ALLOWED_TRANSITIONS.getOrDefault(current, Set.of());
        if (!allowed.contains(target)) {
            throw new InvalidImportJobStatusTransitionException(current, target);
        }
    }

    @Override
    public boolean isTerminal(ImportJobTrackingStatus status) {
        return TERMINAL_STATUSES.contains(status);
    }

    @Override
    public ImportJobTrackingStatus resolveCompletionStatus(int successfulChunks, int failedChunks, int totalChunks) {
        if (successfulChunks <= 0) {
            return ImportJobTrackingStatus.FAILED;
        }
        if (failedChunks <= 0 && successfulChunks >= totalChunks) {
            return ImportJobTrackingStatus.SUCCESS;
        }
        return ImportJobTrackingStatus.PARTIAL_SUCCESS;
    }

    private static Map<ImportJobTrackingStatus, Set<ImportJobTrackingStatus>> buildAllowedTransitions() {
        Map<ImportJobTrackingStatus, Set<ImportJobTrackingStatus>> transitions = new EnumMap<>(ImportJobTrackingStatus.class);
        transitions.put(ImportJobTrackingStatus.PENDING, EnumSet.of(ImportJobTrackingStatus.QUEUED));
        transitions.put(ImportJobTrackingStatus.QUEUED, EnumSet.of(ImportJobTrackingStatus.PROCESSING));
        transitions.put(
                ImportJobTrackingStatus.PROCESSING,
                EnumSet.of(
                        ImportJobTrackingStatus.SUCCESS,
                        ImportJobTrackingStatus.PARTIAL_SUCCESS,
                        ImportJobTrackingStatus.FAILED));
        transitions.put(ImportJobTrackingStatus.FAILED, EnumSet.of(ImportJobTrackingStatus.QUEUED));
        transitions.put(
                ImportJobTrackingStatus.PARTIAL_SUCCESS,
                EnumSet.of(ImportJobTrackingStatus.PROCESSING));
        return transitions;
    }
}
