package com.fayaz.smartbank.enterprise;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;
class EnterpriseRulesTest {
    @Test void rejectsWeakenedThresholdsAndShortHold(){
        assertThrows(IllegalArgumentException.class,()->new EnterprisePolicy(BigDecimal.ONE,new BigDecimal("1000"),new BigDecimal("2000"),new BigDecimal("100"),41,80,15,true,true).validate());
    }
    @Test void policyValidationAcceptsSafeBounds(){assertDoesNotThrow(()->new EnterprisePolicy(BigDecimal.ONE,new BigDecimal("1000"),new BigDecimal("2000"),new BigDecimal("100"),40,70,120,true,true).validate());}
    @Test void signatureIncludesTenantOutcomeAndIdempotency(){
        var c=new EnterpriseOperations.Callback("id","key","SUCCESS");
        assertEquals(EnterpriseOperations.signature("secret","A",c),EnterpriseOperations.signature("secret","A",c));
        assertNotEquals(EnterpriseOperations.signature("secret","B",c),EnterpriseOperations.signature("secret","A",c));
        assertNotEquals(EnterpriseOperations.signature("secret","A",new EnterpriseOperations.Callback("id","key","FAILED")),EnterpriseOperations.signature("secret","A",c));
    }
    @Test void retrievalAndRedaction(){
        assertEquals(2,EnterpriseKnowledge.relevance("Refund scams require action.",EnterpriseKnowledge.terms("How to handle refund scams?")));
        assertFalse(EnterpriseKnowledge.redact("OTP: 123456 email foo@example.com").contains("123456"));
        assertFalse(EnterpriseKnowledge.redact("OTP: 123456 email foo@example.com").contains("foo@example.com"));
    }
}
