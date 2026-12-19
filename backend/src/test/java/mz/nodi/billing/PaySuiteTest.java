package mz.nodi.billing;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class PaySuiteTest {
    @Test void settlementRequiresProviderEvidence() {
        var mapper=new ObjectMapper();
        var id="01H8X9V8X9Y8Z9A8B8C8D8E8F8";
        for(String method:new String[]{"MPESA","EMOLA"}) {
            var order=new PaySuite.Order(UUID.randomUUID(),10050,method);
            var data=mapper.createObjectNode().put("id",id).put("amount",100.50)
                .put("reference",order.code()).put("status","pending").put("method",method)
                .put("checkout_url","https://paysuite.tech/checkout/"+id);
            assertEquals(id,PaySuite.checkout(order,data).id());
            assertThrows(ResponseStatusException.class,()->PaySuite.checkout(order,
                    data.deepCopy().put("checkout_url","https://example.org/checkout/"+id)));
            assertTrue(PaySuite.receipt(order,id,data).isEmpty());
            data.put("status","completed");
            assertTrue(PaySuite.receipt(order,id,data).isEmpty());
            data.putObject("transaction").put("status","completed").put("transaction_id","receipt9");
            assertEquals("receipt9",PaySuite.receipt(order,id,data).orElseThrow());
            for(String field:new String[]{"method","currency","reference","id","amount"})
                assertThrows(ResponseStatusException.class,()->PaySuite.receipt(order,id,data.deepCopy().put(field,"wrong")));
            assertThrows(ResponseStatusException.class,()->PaySuite.receipt(order,id,data.deepCopy().put("amount",100.51)));
        }
    }
}
