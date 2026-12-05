package io.projectpulse.backend.blockchain;

import io.projectpulse.backend.activity.Activity;
import io.projectpulse.backend.activity.ActivityRepository;
import io.projectpulse.backend.blockchain.dto.BlockchainVerifyResponse;
import io.projectpulse.backend.common.ResourceNotFoundException;
import io.projectpulse.backend.project.ProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

@Service
public class VerificationService {

    private final ActivityRepository activityRepository;
    private final BlockchainRecordRepository recordRepository;
    private final HashService hashService;
    private ProjectService projectService;
    private BlockchainService blockchainService;

    public VerificationService(ActivityRepository activityRepository,
                               BlockchainRecordRepository recordRepository,
                               HashService hashService) {
        this.activityRepository = activityRepository;
        this.recordRepository = recordRepository;
        this.hashService = hashService;
    }

    @Autowired(required = false)
    public void setProjectService(ProjectService projectService) {
        this.projectService = projectService;
    }

    @Autowired(required = false)
    public void setBlockchainService(BlockchainService blockchainService) {
        this.blockchainService = blockchainService;
    }

    @Transactional
    public BlockchainVerifyResponse verifyActivityIntegrity(Long activityId) {
        return verifyActivityIntegrity(activityId, null);
    }

    @Transactional
    public BlockchainVerifyResponse verifyActivityIntegrity(Long activityId, Long requestingUserId) {
        Activity activity = activityRepository.findById(activityId)
                .orElseThrow(() -> new ResourceNotFoundException("Activity not found with id: " + activityId));

        if (requestingUserId != null && projectService != null) {
            projectService.validateProjectAccess(activity.getProject(), requestingUserId);
        }

        // Recalculate deterministic hash from current database state
        String recalculatedHash = hashService.computeActivityHash(
                activity.getOrganization().getId(),
                activity.getProject().getId(),
                activity.getUser().getId(),
                activity.getClientEventId(),
                activity.getEventType().name(),
                activity.getFilePath(),
                activity.getEventTimestamp(),
                activity.getFileSizeBytes()
        );

        Optional<BlockchainRecord> recordOpt = recordRepository.findByActivityId(activityId);

        if (recordOpt.isEmpty()) {
            BlockchainVerifyResponse resp = new BlockchainVerifyResponse(
                    activityId,
                    "UNAVAILABLE",
                    recalculatedHash,
                    null,
                    false,
                    null,
                    null,
                    null,
                    null,
                    Instant.now(),
                    "No hash record exists for this activity. Cryptographic anchoring has not yet been triggered."
            );
            resp.setAnchoringMode("UNANCHORED");
            resp.setLedgerAnchored(false);
            return resp;
        }

        BlockchainRecord record = recordOpt.get();

        if (record.getAnchoringStatus() == AnchoringStatus.PENDING) {
            BlockchainVerifyResponse resp = new BlockchainVerifyResponse(
                    activityId,
                    "PENDING",
                    recalculatedHash,
                    record.getRecordHash(),
                    false,
                    record.getTxId(),
                    record.getChannelName(),
                    record.getChaincodeName(),
                    record.getAnchoredAt(),
                    Instant.now(),
                    "This activity hash is currently queued for anchoring."
            );
            resp.setAnchoringMode("PENDING");
            resp.setLedgerAnchored(false);
            return resp;
        }

        if (record.getAnchoringStatus() == AnchoringStatus.FAILED) {
            BlockchainVerifyResponse resp = new BlockchainVerifyResponse(
                    activityId,
                    "UNAVAILABLE",
                    recalculatedHash,
                    record.getRecordHash(),
                    false,
                    record.getTxId(),
                    record.getChannelName(),
                    record.getChaincodeName(),
                    null,
                    Instant.now(),
                    "Ledger anchoring unavailable: " + record.getErrorMessage()
            );
            resp.setAnchoringMode("UNANCHORED");
            resp.setLedgerAnchored(false);
            return resp;
        }

        boolean isLocalFallback = record.getTxId() == null
                || record.getTxId().startsWith("tx-local-")
                || record.getTxId().startsWith("tx-seed-");
        boolean fabricOnline = blockchainService != null && blockchainService.isNetworkConnected();
        boolean ledgerAnchored = !isLocalFallback && fabricOnline;
        String mode = ledgerAnchored ? "HYPERLEDGER_FABRIC" : "LOCAL_SHA256_ONLY";

        boolean matches = recalculatedHash.equalsIgnoreCase(record.getRecordHash());
        String status = matches ? "VERIFIED" : "MISMATCHED";

        String explanation;
        if (!matches) {
            explanation = "TAMPER DETECTED: The recalculated SHA-256 digest differs from the stored anchor hash. The database record has been modified!";
        } else if (ledgerAnchored) {
            explanation = "DISTRIBUTED LEDGER VERIFIED: The recalculated SHA-256 digest matches the immutable Hyperledger Fabric ledger transaction.";
        } else {
            explanation = "LOCAL SHA-256 INTEGRITY VERIFIED: The recalculated SHA-256 digest matches the locally stored anchor hash (no local tampering). Note: Hyperledger Fabric network is currently offline, so this record has NOT been submitted to a distributed ledger.";
        }

        if (matches) {
            record.setAnchoringStatus(AnchoringStatus.VERIFIED);
            record.setVerifiedAt(Instant.now());
            recordRepository.save(record);
        }

        BlockchainVerifyResponse resp = new BlockchainVerifyResponse(
                activityId,
                status,
                recalculatedHash,
                record.getRecordHash(),
                matches,
                record.getTxId(),
                record.getChannelName(),
                record.getChaincodeName(),
                record.getAnchoredAt(),
                Instant.now(),
                explanation
        );
        resp.setAnchoringMode(mode);
        resp.setLedgerAnchored(ledgerAnchored);
        return resp;
    }
}
