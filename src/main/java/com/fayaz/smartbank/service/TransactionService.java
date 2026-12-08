package com.fayaz.smartbank.service;

import com.fayaz.smartbank.dto.TransferRequest;
import com.fayaz.smartbank.dto.TransferResponse;
import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.access.AccessDeniedException;
import java.security.SecureRandom;
import java.time.*;
import java.util.ArrayList;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TransactionService {
    private static final int HIGH_RISK_THRESHOLD = 70;

    private final AccountRepository accountRepository;
    private final BeneficiaryRepository beneficiaryRepository;
    private final CustomerRepository customerRepository;
    private final DeviceRepository deviceRepository;
    private final TransactionRepository transactionRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final RiskAssessmentRepository riskAssessmentRepository;
    private final RiskAssessmentService riskAssessmentService;
    private final PasswordEncoder passwordEncoder;
    private final MailService mailService;
    private final TransferEvents events;
    private final TransferOtpRepository otps;
    private final HoldPolicy policy;
    private final Clock clock;
    private final DeviceService devices;
    private final HoldSecrets secrets;
    private LocalDateTime now() { return LocalDateTime.now(clock); }
    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;
    private static final SecureRandom RANDOM = new SecureRandom();
    @Value("${smartbank.transfer.daily-limit:100000}")
    private BigDecimal dailyLimit;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private com.fayaz.smartbank.enterprise.BankingPolicy bankingPolicy;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private com.fayaz.smartbank.enterprise.BankReviewService bankReviews;
    private com.fayaz.smartbank.enterprise.BankingPolicy.Snapshot activePolicy(){return bankingPolicy==null?null:bankingPolicy.active();}
    private boolean officerReview(Transaction tx,boolean approve,String reason){
        if(bankReviews==null)return true;
        var auth=org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if(auth==null||!(auth.getPrincipal() instanceof User officer))throw new AccessDeniedException("Officer review required");
        return bankReviews.review("TRANSFER",tx.getId(),officer,approve,reason);
    }



    @Transactional(isolation = Isolation.READ_COMMITTED)
    public TransferResponse transfer(TransferRequest request, User authenticatedUser) {
        if (request == null || request.sourceAccountId() == null || request.beneficiaryId() == null) {
            throw new IllegalArgumentException("Source account and beneficiary are required");
        }
        validateAmount(request.amount());
        var snapshot=activePolicy();
        var institutionPolicy=snapshot==null?null:snapshot.policy();
        if(institutionPolicy!=null&&(request.amount().compareTo(institutionPolicy.minAmount())<0||request.amount().compareTo(institutionPolicy.maxAmount())>0))throw new IllegalArgumentException("Amount is outside the institution policy limits.");

        Account source = getAccountForUpdate(request.sourceAccountId());
        validateActiveAccount(source);
        Customer customer = source.getCustomer();
        if (authenticatedUser == null || authenticatedUser.getRole() != Role.CUSTOMER || authenticatedUser.getStatus() != UserStatus.ACTIVE
                || customer == null || customer.getUser() == null || !customer.getUser().getId().equals(authenticatedUser.getId()))
            throw new AccessDeniedException("Not your account");
        CustomerService.requireVerified(customer);
        if (source.getBalance().compareTo(request.amount()) < 0) {
            throw new IllegalStateException("Insufficient account balance");
        }

        Beneficiary beneficiary = beneficiaryRepository.findById(request.beneficiaryId())
                .orElseThrow(() -> new IllegalArgumentException("Beneficiary not found"));
        if (!customer.getId().equals(beneficiary.getCustomer().getId())) {
            throw new IllegalArgumentException("Beneficiary does not belong to the authenticated customer");
        }
        if (beneficiary.getStatus() != BeneficiaryStatus.ACTIVE) {
            throw new IllegalStateException("Beneficiary is not active");
        }

        enforceDailyLimit(source, request.amount());
        String deviceIdentifier = request.deviceIdentifier().trim();
        if (deviceIdentifier.isBlank() || deviceIdentifier.length() > 255) {
            throw new IllegalArgumentException("Invalid device identifier");
        }
        Device device = deviceRepository.findByCustomerIdAndDeviceIdentifier(customer.getId(), deviceIdentifier).orElse(null);
        boolean newDevice = devices.trustedReleaseDevice(customer.getId()) == null;
        if (device == null) {
            device = Device.builder()
                    .customer(customer)
                    .deviceIdentifier(deviceIdentifier)
                    .deviceName("Web Browser")
                    .trusted(false)
                    .lastSeenAt(LocalDateTime.now())
                    .build();
            deviceRepository.save(device);
        } else {
            device.setLastSeenAt(LocalDateTime.now());
            deviceRepository.save(device);
        }

        boolean highAmount = request.amount().compareTo(institutionPolicy==null?new BigDecimal("50000.00"):institutionPolicy.highAmount()) >= 0;
        boolean newBeneficiary = policy.newPayee(beneficiary.getCreatedAt(), now());
        boolean frequent = transactionRepository.countBySourceAccountIdAndCreatedAtAfter(
                source.getId(), now().minusMinutes(10)) >= 5;

        // Personal baseline: needs at least 3 completed transfers, then flags >= 5x the average (and >= Rs 5,000)
        boolean unusualAmount = false;
        if (transactionRepository.countBySourceAccountIdAndStatus(source.getId(), TransactionStatus.COMPLETED) >= 3) {
            Double avg = transactionRepository.averageCompletedAmount(source.getId());
            unusualAmount = avg != null
                    && request.amount().compareTo(new BigDecimal("5000.00")) >= 0
                    && request.amount().doubleValue() >= avg * 5;
        }
        int hourIst = java.time.ZonedDateTime.now(clock.withZone(java.time.ZoneId.of("Asia/Kolkata"))).getHour();
        boolean lateNightLarge = hourIst < 5 && request.amount().compareTo(new BigDecimal("10000.00")) >= 0;

        boolean scam = RiskAssessmentService.hasScamPattern(cleanDescription(request.description()));
        boolean cooling = policy.largeNewPayee(newBeneficiary, request.amount());
        RiskAssessmentService.RiskResult rawRisk = riskAssessmentService.calculateRisk(
                newDevice, newBeneficiary, highAmount, frequent, true, unusualAmount, lateNightLarge, scam);
        RiskLevel level=institutionPolicy==null?rawRisk.riskLevel():rawRisk.score()>=institutionPolicy.highScore()?RiskLevel.HIGH:rawRisk.score()>=institutionPolicy.mediumScore()?RiskLevel.MEDIUM:RiskLevel.LOW;
        RiskAssessmentService.RiskResult risk = new RiskAssessmentService.RiskResult(rawRisk.score(), level,
                rawRisk.reasons() + (cooling ? " New beneficiary cooling-off period applies." : ""),
                rawRisk.requiresVerification() || cooling || level!=RiskLevel.LOW);
        var decision = policy.decide(risk.riskLevel(), risk.requiresVerification(), cooling, now());
        if(institutionPolicy!=null&&decision.until()!=null){var configured=now().plusMinutes(institutionPolicy.holdMinutes());if(configured.isAfter(decision.until()))decision=new HoldPolicy.Decision(decision.status(),decision.mode(),configured);}
        TransactionStatus status = decision.status();
        String nonce = decision.until() == null ? null : HoldSecrets.randomToken();
        List<String> codes = new ArrayList<>();
        if (newDevice) codes.add("NEW_DEVICE");
        if (newBeneficiary) codes.add("NEW_BENEFICIARY");
        if (highAmount) codes.add("HIGH_AMOUNT");
        if (frequent) codes.add("FREQUENT_TRANSFERS");
        if (unusualAmount) codes.add("UNUSUAL_AMOUNT");
        if (lateNightLarge) codes.add("LATE_NIGHT");
        if (scam) codes.add("SCAM_LANGUAGE");
        if (cooling) codes.add("COOLING_OFF");

        Transaction transaction = Transaction.builder()
                .transactionReference(generateTransactionReference())
                .policyVersion(snapshot==null?null:snapshot.version())
                .sourceAccount(source)
                .beneficiary(beneficiary)
                .destinationAccount(findInternalDestinationAccount(beneficiary))
                .transactionType(TransactionType.TRANSFER)
                .amount(request.amount())
                .description(cleanDescription(request.description()))
                .status(status)
                .riskScore(risk.score())
                .riskReason(risk.reasons())
                .riskCodes(String.join(",", codes))
                .holdUntil(decision.until()).holdMode(decision.mode()).releasedVia(ReleasedVia.NONE)
                .releaseAfter(decision.until()).cancelNonce(nonce)
                .cancelTokenHash(nonce == null ? null : HoldSecrets.hash(secrets.cancelToken(nonce)))
                .build();
        transaction = transactionRepository.save(transaction);
        saveRiskAssessment(transaction, risk);

        events.audit(transaction, "TRANSFER_REQUESTED", null, false);
        events.audit(transaction, status == TransactionStatus.COMPLETED ? "RISK_CLEARED" : "TRANSFER_HELD", risk.reasons(), true);
        if (status == TransactionStatus.COMPLETED) {
            completeFinancialTransfer(transaction);
        } else {
            events.notifyCustomer(source, transaction, "Transfer held",
                    "INR " + transaction.getAmount() + " to " + beneficiary.getBeneficiaryName() + " was not debited. " + risk.reasons()
                    + " Hold ends at " + transaction.getHoldUntil() + " (server time). "
                    + (status == TransactionStatus.BLOCKED ? "Expires unless verified." : "May release automatically.")
                    + " If you did not request this transfer, cancel it immediately and contact support.");
        }
        return response(transaction, source);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Transaction approvePendingTransaction(Long id, String reason) {
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Support override reason required");
        Transaction tx = locked(id);
        assertLiveHold(tx);
        if(!officerReview(tx,true,reason))return tx;
        completeFinancialTransfer(tx);
        tx.setReleasedVia(ReleasedVia.SUPPORT);
        events.audit(tx,"OFFICER_APPROVED",reason,false);
        return tx;
    }

    @Transactional
    public Transaction rejectPendingTransaction(Long id, String reason) {
        Transaction tx=locked(id);
        assertAwaiting(tx);
        if(!officerReview(tx,false,reason==null?"Support review":reason))return tx;
        fail(tx,"Rejected by officer: "+(reason==null?"Support review":reason),"OFFICER_REJECTED",false);
        return tx;
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public String requestTransferOtp(String reference, User user) {
        Transaction tx=ownedHold(reference,user);
        assertLiveHold(tx);
        CustomerService.requireVerified(tx.getSourceAccount().getCustomer());
        if (tx.getStatus()!=TransactionStatus.BLOCKED&&devices.trustedReleaseDevice(tx.getSourceAccount().getCustomer().getId()) != null) return "DEVICE";
        var previous=otps.findFirstByTransactionIdOrderByIdDesc(tx.getId()).orElse(null);
        if (previous!=null && previous.getCreatedAt().plusSeconds(policy.resendSeconds).isAfter(now()))
            throw new IllegalStateException("Wait "+policy.resendSeconds+" seconds before requesting another code.");
        if (otps.countByTransactionId(tx.getId())>=20) throw new IllegalStateException("OTP request limit reached. Contact support.");
        String otp=String.format(java.util.Locale.ROOT,"%06d",RANDOM.nextInt(1_000_000));
        try { mailService.send(tx.getSourceAccount().getCustomer().getUser().getEmail(),"SmartBank transfer verification",
            "Code: "+otp+"\nReference: "+reference+"\nAmount: INR "+tx.getAmount()+"\nExpires in "+policy.otpMinutes+" minutes. Never share this code."); }
        catch(RuntimeException e) { throw new IllegalStateException("Unable to deliver verification email. Please try again or contact support."); }
        if(previous!=null) { previous.setUsed(true); otps.save(previous); }
        otps.save(TransferOtp.builder().transactionId(tx.getId()).codeHash(passwordEncoder.encode(otp))
            .createdAt(now()).expiresAt(now().plusMinutes(policy.otpMinutes)).build());
        events.audit(tx,"OTP_SENT",null,true);
        return "OTP";
    }

    @Transactional(isolation=Isolation.READ_COMMITTED,noRollbackFor=InvalidOtpException.class)
    public TransferResponse confirmTransfer(String reference,String otp,User user) {
        Transaction tx=ownedHold(reference,user);
        assertLiveHold(tx);
        Customer customer=CustomerService.requireVerified(tx.getSourceAccount().getCustomer());
        boolean device=otp==null || otp.isBlank();
        if(device) {
            if(tx.getStatus()==TransactionStatus.BLOCKED||devices.trustedReleaseDevice(customer.getId())==null) throw new IllegalStateException("Email verification required.");
        } else {
            TransferOtp challenge=otps.findFirstByTransactionIdOrderByIdDesc(tx.getId()).orElseThrow(()->new IllegalStateException("Request a new email verification code."));
            if(challenge.isUsed() || !challenge.getExpiresAt().isAfter(now()) || challenge.getAttempts()>=policy.maxAttempts)
                throw new IllegalStateException("Request a new email verification code.");
            if(!otp.matches("[0-9]{6}") || !passwordEncoder.matches(otp,challenge.getCodeHash())) {
                challenge.setAttempts(challenge.getAttempts()+1);
                if(challenge.getAttempts()>=policy.maxAttempts) challenge.setUsed(true);
                otps.save(challenge);
                events.audit(tx,"OTP_FAILED",null,false);
                throw new InvalidOtpException("Incorrect verification code. Request another code after "+policy.maxAttempts+" failed attempts.");
            }
            challenge.setUsed(true); otps.save(challenge);
        }
        completeFinancialTransfer(tx);
        tx.setReleasedVia(device?ReleasedVia.DEVICE:ReleasedVia.OTP);
        if(bankReviews!=null)bankReviews.supersede("TRANSFER",tx.getId());
        String credential=device?null:devices.grantReleaseTrust(customer);
        events.audit(tx,device?"CUSTOMER_DEVICE_VERIFIED":"CUSTOMER_OTP_VERIFIED",null,false);
        return response(tx,tx.getSourceAccount(),credential);
    }

    @Transactional
    public void cancelHold(String reference,User user) {
        Transaction tx=ownedHold(reference,user);
        assertLiveHold(tx);
        fail(tx,"Cancelled by customer","CUSTOMER_CANCELLED",false);
    }

    @Transactional
    public void cancelByToken(String token) {
        if(token==null || !token.matches("[A-Za-z0-9_-]{43}")) return;
        transactionRepository.findCancelForUpdate(HoldSecrets.hash(token)).ifPresent(tx->{
            if(isHeld(tx) && tx.getHoldUntil()!=null && tx.getHoldUntil().isAfter(now()))
                fail(tx,"Cancelled via email","EMAIL_CANCELLED",true);
        });
    }

    @Transactional(isolation=Isolation.READ_COMMITTED)
    public void processDueHold(Long id) {
        Transaction tx=locked(id);
        if(!isHeld(tx)) return;
        // Legacy holds were not authorized for timed automatic release. Fail closed.
        if(tx.getHoldUntil()==null) {
            tx.setHoldMode(HoldMode.MANUAL_RELEASE);
            tx.setHoldUntil(tx.getCreatedAt().plusHours(policy.highHours));
        }
        if(tx.getHoldUntil().isAfter(now())) return;
        if(tx.getHoldMode()!=HoldMode.AUTO_RELEASE || tx.getStatus()!=TransactionStatus.PENDING) {
            fail(tx,"Expired without verification","HOLD_EXPIRED",true);
            return;
        }
        try {
            completeFinancialTransfer(tx);
            tx.setReleasedVia(ReleasedVia.AUTO);
            if(bankReviews!=null)bankReviews.supersede("TRANSFER",tx.getId());
            events.audit(tx,"HOLD_AUTO_RELEASED",null,true);
        } catch(IllegalArgumentException | IllegalStateException | AccessDeniedException ex) {
            // All business validation precedes any ledger/account mutation.
            fail(tx,ex.getMessage(),"HOLD_AUTO_RELEASE_FAILED",true);
        }
    }

    public static class InvalidOtpException extends IllegalArgumentException {
        public InvalidOtpException(String message) { super(message); }
    }
    private Transaction ownedHold(String reference,User user) {
        if(user==null || user.getRole()!=Role.CUSTOMER || user.getStatus()!=UserStatus.ACTIVE) throw new AccessDeniedException("Customer access required");
        Transaction tx=transactionRepository.findReferenceForUpdate(reference).orElseThrow(()->new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Transfer not found"));
        if(!tx.getSourceAccount().getCustomer().getUser().getId().equals(user.getId()))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Transfer not found");
        return tx;
    }
    private Transaction locked(Long id) {
        return transactionRepository.findForUpdate(id).orElseThrow(()->new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Transaction not found"));
    }
    private boolean isHeld(Transaction tx) { return tx.getStatus()==TransactionStatus.PENDING || tx.getStatus()==TransactionStatus.BLOCKED; }
    private void assertAwaiting(Transaction tx) { if(!isHeld(tx)) throw new IllegalStateException("Transfer is not awaiting review"); }
    private void assertLiveHold(Transaction tx) {
        assertAwaiting(tx);
        LocalDateTime end=tx.getHoldUntil()!=null?tx.getHoldUntil():tx.getCreatedAt().plusHours(policy.highHours);
        if(!end.isAfter(now())) throw new IllegalStateException("Hold has expired.");
    }
    private void clearOtp(Transaction tx) {
        tx.setOtpHash(null); tx.setOtpExpiresAt(null);
        tx.setCancelTokenHash(null); tx.setCancelNonce(null);
        if(tx.getId()!=null) otps.findFirstByTransactionIdOrderByIdDesc(tx.getId()).ifPresent(o->{o.setUsed(true);otps.save(o);});
    }
    private void fail(Transaction tx,String reason,String action,boolean system) {
        if(bankReviews!=null)bankReviews.supersede("TRANSFER",tx.getId());
        tx.setStatus(TransactionStatus.FAILED); tx.setFailureReason(reason.substring(0,Math.min(reason.length(),255)));
        clearOtp(tx); transactionRepository.save(tx);
        events.audit(tx,action,reason,system);
        events.notifyCustomer(tx.getSourceAccount(),tx,"Transfer not completed",reason+". No funds were debited.");
    }
    private TransferResponse response(Transaction tx,Account source) {return response(tx,source,null);}
    private TransferResponse response(Transaction tx,Account source,String credential) {
        String level=riskAssessmentRepository.findByTransactionId(tx.getId()).map(r->r.getRiskLevel().name()).orElseGet(()->tx.getRiskScore()>=HIGH_RISK_THRESHOLD?"HIGH":tx.getRiskScore()>=40?"MEDIUM":"LOW");
        return new TransferResponse(tx.getTransactionReference(),tx.getStatus()==TransactionStatus.PENDING?"PENDING_VERIFICATION":tx.getStatus().name(),
            tx.getRiskScore(),level,tx.getRiskReason(),tx.getHoldUntil(),tx.getHoldUntil(),tx.getHoldMode()==null?null:tx.getHoldMode().name(),
            tx.getReleasedVia()==null?"NONE":tx.getReleasedVia().name(),credential,source.getBalance());
    }

    @Transactional(readOnly = true)
    public Transaction getTransaction(Long transactionId) {
        return transactionRepository.findById(transactionId)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Transaction not found"));
    }

    @Transactional(readOnly = true)
    public Transaction getByReference(String reference) {
        return transactionRepository.findByTransactionReference(reference)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.NOT_FOUND,"Transaction not found"));
    }

    @Transactional(readOnly = true)
    public List<Transaction> getAccountTransactions(Long accountId) {
        return transactionRepository.findByAccountIdIncludingIncoming(accountId);
    }

    @Transactional(readOnly = true)
    public List<Transaction> getPendingTransactions() {
        return transactionRepository.findByStatusOrderByCreatedAtDesc(TransactionStatus.PENDING);
    }

    @Transactional(readOnly = true)
    public List<Transaction> getBlockedTransactions() {
        return transactionRepository.findByStatusOrderByCreatedAtDesc(TransactionStatus.BLOCKED);
    }

    @Transactional(readOnly = true)
    public List<Transaction> getHighRiskTransactions() {
        return transactionRepository.findByRiskScoreGreaterThanEqual(HIGH_RISK_THRESHOLD);
    }

    @Transactional(readOnly = true)
    public List<Transaction> getByStatus(TransactionStatus status) {
        return transactionRepository.findByStatusOrderByCreatedAtDesc(status);
    }

    @Transactional
    public Transaction deposit(Long accountId, BigDecimal amount, String description) {
        validateAmount(amount);
        Account account = getAccountForUpdate(accountId);
        validateActiveAccount(account);
        CustomerService.requireVerified(account.getCustomer());
        BigDecimal newBalance = account.getBalance().add(amount);
        account.setBalance(newBalance);
        accountRepository.save(account);

        Transaction transaction = Transaction.builder()
                .transactionReference(generateTransactionReference())
                .sourceAccount(account)
                .transactionType(TransactionType.DEPOSIT)
                .amount(amount)
                .description(cleanDescription(description))
                .status(TransactionStatus.COMPLETED)
                .riskScore(0)
                .riskReason("Officer deposit")
                .build();
        transaction = transactionRepository.save(transaction);
        ledgerEntryRepository.save(LedgerEntry.builder()
                .transaction(transaction)
                .account(account)
                .entryType(LedgerEntryType.CREDIT)
                .amount(amount)
                .balanceAfter(newBalance)
                .description(transaction.getDescription())
                .build());
        events.audit(transaction, "OFFICER_DEPOSIT", null, false);
        events.notifyCustomer(account, transaction, "Credit received", "INR " + amount + " was credited to your account.");
        return transaction;
    }

    private void enforceDailyLimit(Account source, BigDecimal amount) {
        // Ledger timestamps use the JVM time zone; convert the Indian banking day to that same zone.
        ZoneId india = ZoneId.of("Asia/Kolkata");
        LocalDate day = LocalDate.now(clock.withZone(india));
        LocalDateTime start = day.atStartOfDay(india).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        LocalDateTime end = day.plusDays(1).atStartOfDay(india).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
        BigDecimal spent = ledgerEntryRepository.dailyTransferTotal(source.getId(), start, end);
        var configured=activePolicy(); BigDecimal limit=configured==null?dailyLimit:configured.policy().dailyLimit();
        if(com.fayaz.smartbank.enterprise.EnterpriseAccess.DEFAULT.equals(com.fayaz.smartbank.enterprise.TenantContext.current()))limit=limit.min(dailyLimit);
        if ((spent == null ? BigDecimal.ZERO : spent).add(amount).compareTo(limit) > 0)
            throw new IllegalStateException("Daily transfer limit of INR " + limit + " exceeded.");
    }

    private void completeFinancialTransfer(Transaction transaction) {
        Account source = getAccountForUpdate(transaction.getSourceAccount().getId());
        validateActiveAccount(source);
        if (source.getCustomer() == null || source.getCustomer().getStatus() != CustomerStatus.ACTIVE || source.getCustomer().getUser().getStatus()!=UserStatus.ACTIVE)
            throw new IllegalStateException("Customer account is not active");
        CustomerService.requireVerified(source.getCustomer());
        if (transaction.getBeneficiary() == null || transaction.getBeneficiary().getStatus() != BeneficiaryStatus.ACTIVE)
            throw new IllegalStateException("Beneficiary is not active");
        BigDecimal amount = transaction.getAmount();
        enforceDailyLimit(source, amount);
        if (source.getBalance().compareTo(amount) < 0) {
            throw new IllegalStateException("Insufficient account balance");
        }

        Account destination = transaction.getDestinationAccount();
        if (destination == null && transaction.getBeneficiary() != null) {
            destination = accountRepository.findByAccountNumber(transaction.getBeneficiary().getAccountNumber()).orElse(null);
        }
        if(destination==null&&!com.fayaz.smartbank.enterprise.EnterpriseAccess.DEFAULT.equals(com.fayaz.smartbank.enterprise.TenantContext.current()))throw new IllegalStateException("External settlement is not available for this institution.");
        if (destination != null && destination.getId().equals(source.getId())) {
            throw new IllegalArgumentException("You cannot transfer money to your own account");
        }
        if (destination != null && destination.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalStateException("Beneficiary account is not active");
        }
        if (destination != null) {
            destination = getAccountForUpdate(destination.getId());
            CustomerService.requireVerified(destination.getCustomer());
            if (destination.getStatus() != AccountStatus.ACTIVE) {
                throw new IllegalStateException("Beneficiary account is not active");
            }
        }

        BigDecimal sourceBalance = source.getBalance().subtract(amount);
        source.setBalance(sourceBalance);
        accountRepository.save(source);

        if (destination != null) {
            BigDecimal destinationBalance = destination.getBalance().add(amount);
            destination.setBalance(destinationBalance);
            accountRepository.save(destination);
            transaction.setDestinationAccount(destination);
            ledgerEntryRepository.save(LedgerEntry.builder()
                    .transaction(transaction)
                    .account(destination)
                    .entryType(LedgerEntryType.CREDIT)
                    .amount(amount)
                    .balanceAfter(destinationBalance)
                    .description("Transfer received: " + transaction.getTransactionReference())
                    .build());
        }

        transaction.setSourceAccount(source);
        transaction.setStatus(TransactionStatus.COMPLETED);
        clearOtp(transaction);
        transactionRepository.save(transaction);
        ledgerEntryRepository.save(LedgerEntry.builder()
                .transaction(transaction)
                .account(source)
                .entryType(LedgerEntryType.DEBIT)
                .amount(amount)
                .balanceAfter(sourceBalance)
                .description(transaction.getDescription())
                .build());
        events.audit(transaction, "TRANSFER_COMPLETED", null, true);
        events.notifyCustomer(source, transaction, "Debit completed", "INR " + amount + " was debited from your account.");
        if (destination != null)
            events.notifyCustomer(destination, transaction, "Credit received", "INR " + amount + " was credited to your account.");
    }

    private Account findInternalDestinationAccount(Beneficiary beneficiary) {
        if (beneficiary == null || beneficiary.getAccountNumber() == null) {
            return null;
        }
        String accountNumber = beneficiary.getAccountNumber().trim();
        Account destination = accountRepository.findByAccountNumber(accountNumber).orElse(null);
        if (destination == null) {
            // Be tolerant of accidental spaces/case in manually entered beneficiary details.
            String normalized = accountNumber.replaceAll("\\s+", "").toUpperCase();
            if (!normalized.equals(accountNumber)) {
                destination = accountRepository.findByAccountNumber(normalized).orElse(null);
            }
        }
        if(destination==null&&!com.fayaz.smartbank.enterprise.EnterpriseAccess.DEFAULT.equals(com.fayaz.smartbank.enterprise.TenantContext.current()))throw new IllegalArgumentException("Only same-institution accounts are supported for this banking transfer.");
        if (destination != null && beneficiary.getCustomer() != null
                && destination.getCustomer() != null
                && destination.getCustomer().getId().equals(beneficiary.getCustomer().getId())) {
            throw new IllegalArgumentException("You cannot transfer money to your own account");
        }
        return destination;
    }

    private void saveRiskAssessment(Transaction transaction, RiskAssessmentService.RiskResult risk) {
        riskAssessmentRepository.save(RiskAssessment.builder()
                .transaction(transaction)
                .riskScore(risk.score())
                .riskLevel(risk.riskLevel())
                .reasons(risk.reasons())
                .requiresVerification(risk.requiresVerification())
                .build());
    }

    private Account getAccountForUpdate(Long accountId) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new IllegalArgumentException("Account not found"));
        // A JPA context may already have loaded the row while checking ownership.
        // Refresh under the write lock so balances cannot be overwritten from a stale snapshot.
        entityManager.refresh(account, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return account;
    }

    private void validateActiveAccount(Account account) {
        if (account.getStatus() != AccountStatus.ACTIVE) {
            throw new IllegalStateException("Source account is not active");
        }
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0 || amount.scale() > 2) {
            throw new IllegalArgumentException("Amount must be greater than zero and use at most two decimal places");
        }
    }

    private String cleanDescription(String description) {
        if (description == null) return null;
        String value = description.trim();
        return value.isBlank() ? null : value.substring(0, Math.min(value.length(), 255));
    }

    private String generateTransactionReference() {
        String reference;
        do {
            reference = "SB" + System.currentTimeMillis() + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        } while (transactionRepository.existsByTransactionReference(reference));
        return reference;
    }
}
