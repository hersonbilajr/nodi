package mz.nodi.billing;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

interface PaymentProvider {
    boolean sandbox(boolean local);
    void validate(boolean local, boolean live);

    enum Cash implements PaymentProvider {
        INSTANCE;
        public boolean sandbox(boolean local) { return false; }
        public void validate(boolean local, boolean live) {}
    }

    enum MobileMoney implements PaymentProvider {
        MPESA, EMOLA;
        public boolean sandbox(boolean local) { return local; }
        public void validate(boolean local, boolean live) {
            if (!local && !live) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    static PaymentProvider forMethod(String method) {
        return method.equals("CASH") ? Cash.INSTANCE : MobileMoney.valueOf(method);
    }
}
