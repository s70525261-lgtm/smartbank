package com.fayaz.smartbank.enterprise;

import org.hibernate.context.spi.CurrentTenantIdentifierResolver;
import java.util.function.Supplier;

/** Request/job tenant selection, never taken from arbitrary banking request bodies. */
public final class TenantContext implements CurrentTenantIdentifierResolver<String> {
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();
    public static String current(){String value=CURRENT.get();return value==null?EnterpriseAccess.DEFAULT:value;}
    public static void set(String tenant){if(tenant==null)CURRENT.remove();else CURRENT.set(tenant);}
    public static void clear(){CURRENT.remove();}
    public static <T> T within(String tenant,Supplier<T> task){
        String previous=CURRENT.get();set(tenant);
        try{return task.get();}finally{set(previous);}
    }
    public static void run(String tenant,Runnable task){within(tenant,()->{task.run();return null;});}
    @Override public String resolveCurrentTenantIdentifier(){return current();}
    @Override public boolean validateExistingCurrentSessions(){return true;}
}
