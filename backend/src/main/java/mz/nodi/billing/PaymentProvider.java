package mz.nodi.billing;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

interface PaymentProvider {
    boolean sandbox();
    void validate(boolean local);

    enum Cash implements PaymentProvider {
        INSTANCE;
        public boolean sandbox() { return false; }
        public void validate(boolean local) {}
    }

    enum MobileMoney implements PaymentProvider {
        MPESA, EMOLA;
        public boolean sandbox() { return true; }
        public void validate(boolean local) {
            if (!local) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    static PaymentProvider forMethod(String method) {
        return method.equals("CASH") ? Cash.INSTANCE : MobileMoney.valueOf(method);
    }
}
