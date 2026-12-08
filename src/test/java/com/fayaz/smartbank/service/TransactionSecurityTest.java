package com.fayaz.smartbank.service;
import com.fayaz.smartbank.entity.*;
import com.fayaz.smartbank.repository.*;
import org.junit.jupiter.api.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.*;
import java.math.BigDecimal;
import java.util.Optional;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
class TransactionSecurityTest {
 TransactionRepository txs; TransferOtpRepository otps; PasswordEncoder encoder; MailService mail;
 TransactionService service; User user; Transaction tx; AccountRepository accounts; LedgerEntryRepository ledger;
 HoldPolicy policy; DeviceService devices; Clock clock; TransferOtp otp;
 @BeforeEach void setup(){
  txs=mock(TransactionRepository.class);otps=mock(TransferOtpRepository.class);encoder=mock(PasswordEncoder.class);mail=mock(MailService.class);accounts=mock(AccountRepository.class);ledger=mock(LedgerEntryRepository.class);devices=mock(DeviceService.class);
  clock=Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"),ZoneOffset.UTC);
  policy=new HoldPolicy();policy.newPayeeHours=24;policy.newPayeeAmount=new BigDecimal("10000");policy.highHours=24;policy.mediumMinutes=120;policy.otpMinutes=5;policy.maxAttempts=5;policy.resendSeconds=60;
  service=new TransactionService(accounts,mock(BeneficiaryRepository.class),mock(CustomerRepository.class),mock(DeviceRepository.class),txs,ledger,mock(RiskAssessmentRepository.class),new RiskAssessmentService(),encoder,mail,mock(TransferEvents.class),otps,policy,clock,devices,mock(HoldSecrets.class));
  org.springframework.test.util.ReflectionTestUtils.setField(service,"entityManager",mock(jakarta.persistence.EntityManager.class));
  org.springframework.test.util.ReflectionTestUtils.setField(service,"dailyLimit",new BigDecimal("100000"));
  user=User.builder().id(1L).role(Role.CUSTOMER).status(UserStatus.ACTIVE).email("test@example.com").build();
  var customer=Customer.builder().id(1L).user(user).status(CustomerStatus.ACTIVE).kycStatus(KycStatus.VERIFIED).build();
  var account=Account.builder().id(1L).customer(customer).status(AccountStatus.ACTIVE).balance(new BigDecimal("100000")).build();
  tx=Transaction.builder().id(1L).transactionReference("REF").sourceAccount(account).createdAt(LocalDateTime.now(clock)).holdUntil(LocalDateTime.now(clock).plusHours(24)).holdMode(HoldMode.MANUAL_RELEASE).riskScore(70).status(TransactionStatus.BLOCKED).amount(new BigDecimal("2000")).beneficiary(Beneficiary.builder().status(BeneficiaryStatus.ACTIVE).accountNumber("OTHER").build()).build();
  otp=TransferOtp.builder().transactionId(1L).codeHash("hash").createdAt(LocalDateTime.now(clock).minusMinutes(2)).expiresAt(LocalDateTime.now(clock).plusMinutes(3)).build();
  when(txs.findReferenceForUpdate("REF")).thenReturn(Optional.of(tx));when(txs.findForUpdate(1L)).thenReturn(Optional.of(tx));
  when(otps.findFirstByTransactionIdOrderByIdDesc(1L)).thenReturn(Optional.of(otp));when(accounts.findByIdForUpdate(1L)).thenReturn(Optional.of(account));
 }
 @Test void policyBoundary(){
  var now=LocalDateTime.now(clock);
  assertEquals(TransactionStatus.COMPLETED,policy.decide(RiskLevel.LOW,false,false,now).status());
  assertFalse(policy.largeNewPayee(true,new BigDecimal("9999.99")));
  assertTrue(policy.largeNewPayee(true,new BigDecimal("10000.00")));
  assertEquals(HoldMode.AUTO_RELEASE,policy.decide(RiskLevel.LOW,false,true,now).mode());
  assertEquals(now.plusHours(2),policy.decide(RiskLevel.MEDIUM,true,false,now).until());
  assertEquals(HoldMode.MANUAL_RELEASE,policy.decide(RiskLevel.HIGH,true,true,now).mode());
 }
 @Test void wrongAndFifthAttempt(){otp.setAttempts(4);assertThrows(TransactionService.InvalidOtpException.class,()->service.confirmTransfer("REF","123456",user));assertEquals(5,otp.getAttempts());assertTrue(otp.isUsed());verifyNoInteractions(ledger);}
 @Test void expiredAndUsed(){otp.setExpiresAt(LocalDateTime.now(clock));assertThrows(IllegalStateException.class,()->service.confirmTransfer("REF","123456",user));otp.setExpiresAt(LocalDateTime.now(clock).plusMinutes(1));otp.setUsed(true);assertThrows(IllegalStateException.class,()->service.confirmTransfer("REF","123456",user));}
 @Test void cannotClaimDevice(){assertThrows(IllegalStateException.class,()->service.confirmTransfer("REF",null,user));verifyNoInteractions(ledger);}
 @Test void ownership(){var other=User.builder().id(2L).role(Role.CUSTOMER).status(UserStatus.ACTIVE).build();assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.requestTransferOtp("REF",other));assertThrows(org.springframework.web.server.ResponseStatusException.class,()->service.cancelHold("REF",other));}
 @Test void otpReleaseOnce(){when(encoder.matches("123456","hash")).thenReturn(true);assertEquals("COMPLETED",service.confirmTransfer("REF","123456",user).status());assertEquals(ReleasedVia.OTP,tx.getReleasedVia());assertTrue(otp.isUsed());assertThrows(IllegalStateException.class,()->service.confirmTransfer("REF","123456",user));assertThrows(IllegalStateException.class,()->service.cancelHold("REF",user));verify(ledger,times(1)).save(any(LedgerEntry.class));}
 @Test void manualNeverAutoReleases(){tx.setHoldUntil(LocalDateTime.now(clock));service.processDueHold(1L);assertEquals(TransactionStatus.FAILED,tx.getStatus());verifyNoInteractions(ledger);}
 @Test void autoReleaseInsufficient(){tx.setHoldMode(HoldMode.AUTO_RELEASE);tx.setStatus(TransactionStatus.PENDING);tx.setHoldUntil(LocalDateTime.now(clock));tx.getSourceAccount().setBalance(BigDecimal.ONE);service.processDueHold(1L);assertEquals(TransactionStatus.FAILED,tx.getStatus());assertEquals(BigDecimal.ONE,tx.getSourceAccount().getBalance());verify(ledger,never()).save(any());}
 @Test void autoOnlyAtDeadline(){tx.setHoldMode(HoldMode.AUTO_RELEASE);tx.setStatus(TransactionStatus.PENDING);service.processDueHold(1L);assertEquals(TransactionStatus.PENDING,tx.getStatus());tx.setHoldUntil(LocalDateTime.now(clock));service.processDueHold(1L);assertEquals(TransactionStatus.COMPLETED,tx.getStatus());assertEquals(ReleasedVia.AUTO,tx.getReleasedVia());verify(ledger,times(1)).save(any(LedgerEntry.class));}
 @Test void officerLimit(){when(ledger.dailyTransferTotal(eq(1L),any(),any())).thenReturn(new BigDecimal("99000"));assertThrows(IllegalStateException.class,()->service.approvePendingTransaction(1L,"Verified support case"));verify(ledger,never()).save(any());}
 @Test void trustedCredentialReleasesWithoutOtp(){
   tx.setStatus(TransactionStatus.PENDING);
   when(devices.trustedReleaseDevice(1L)).thenReturn(Device.builder().trusted(true).build());
   assertEquals("DEVICE",service.requestTransferOtp("REF",user));
   assertEquals("COMPLETED",service.confirmTransfer("REF",null,user).status());assertEquals(ReleasedVia.DEVICE,tx.getReleasedVia());
   verifyNoInteractions(mail,encoder);verify(ledger,times(1)).save(any(LedgerEntry.class));
 }
 @Test void highRiskStillRequiresEmailOnTrustedDevice(){
   when(devices.trustedReleaseDevice(1L)).thenReturn(Device.builder().trusted(true).build());
   assertThrows(IllegalStateException.class,()->service.confirmTransfer("REF",null,user));verifyNoInteractions(ledger);
 }
 @Test void cancellationTokenOnlyWorksWhileHeld(){
   String token=HoldSecrets.randomToken();
   when(txs.findCancelForUpdate(HoldSecrets.hash(token))).thenReturn(Optional.of(tx));
   service.cancelByToken(HoldSecrets.randomToken());assertEquals(TransactionStatus.BLOCKED,tx.getStatus());
   tx.setHoldUntil(LocalDateTime.now(clock));service.cancelByToken(token);assertEquals(TransactionStatus.BLOCKED,tx.getStatus());
   tx.setHoldUntil(LocalDateTime.now(clock).plusHours(1));service.cancelByToken(token);assertEquals(TransactionStatus.FAILED,tx.getStatus());
   service.cancelByToken(token);assertEquals(TransactionStatus.FAILED,tx.getStatus());verifyNoInteractions(ledger);
 }
 @Test void schedulerQueriesClockAndProcessesEligibleRows(){
   when(txs.findDueHolds(java.util.List.of(TransactionStatus.PENDING,TransactionStatus.BLOCKED),LocalDateTime.now(clock))).thenReturn(java.util.List.of(1L));
   var serviceMock=mock(TransactionService.class);new HoldReleaseJob(txs,serviceMock,clock).releaseDue();verify(serviceMock).processDueHold(1L);
 }
}
