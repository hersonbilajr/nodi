package mz.nodi;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.time.Duration;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
class OtpDelivery {
    private final boolean local, disabled;
    private final String account, token, sender;
    interface Transport {
        int send(HttpRequest request) throws java.io.IOException, InterruptedException;
    }
    private final Transport transport;

    private static Transport twilio() {
        var http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        return request -> http.send(request,HttpResponse.BodyHandlers.discarding()).statusCode();
    }


    @org.springframework.beans.factory.annotation.Autowired
    OtpDelivery(Environment env) { this(env,twilio()); }

    OtpDelivery(Environment env, Transport transport) {
        this.transport=transport;
        var profiles=List.of(env.getActiveProfiles());
        local=profiles.equals(List.of("local"));
        if(!local && !profiles.equals(List.of("production")))
            throw new IllegalStateException("Choose exactly one deployment profile");
        disabled="true".equals(env.getProperty("NODI_SMS_DISABLED"));
        account=env.getProperty("TWILIO_ACCOUNT_SID","");
        token=env.getProperty("TWILIO_AUTH_TOKEN","");
        sender=env.getProperty("TWILIO_FROM","");
        if(!local) {
            String documentKey=env.getProperty("DOCUMENT_SECRET","");
            if((!disabled && (!account.matches("AC[a-fA-F0-9]{32}") || token.isBlank() ||
               !sender.matches("[+][1-9][0-9]{7,14}|(?=.*[A-Za-z])[A-Za-z0-9 ]{1,11}"))) || Base64.getDecoder().decode(documentKey).length<32 ||
               Arrays.equals(Base64.getDecoder().decode(documentKey),Base64.getDecoder().decode(env.getRequiredProperty("JWT_SECRET"))))
                throw new IllegalStateException("Missing SMS configuration or independent document key");
        }
    }

    String deliver(String phone,String code) {
        if(disabled) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        if(local) return code;
        if(!phone.matches("[+]2588[2-7][0-9]{7}")) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        String form="To="+URLEncoder.encode(phone,UTF_8)+"&From="+URLEncoder.encode(sender,UTF_8)
            +"&Body="+URLEncoder.encode("NODI: "+code+". Valido por 5 minutos. Nao partilhes este codigo.",UTF_8);
        var request=HttpRequest.newBuilder(URI.create("https://api.twilio.com/2010-04-01/Accounts/"+account+"/Messages.json"))
            .timeout(Duration.ofSeconds(6))
            .header("Authorization","Basic "+Base64.getEncoder().encodeToString((account+":"+token).getBytes(UTF_8)))
            .header("Content-Type","application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form)).build();
        try {
            int status=transport.send(request);
            if(status==201) return null;
        } catch(InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch(java.io.IOException ignored) {
            // Never include the provider response, phone or form in logs.
        }
        throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
    }
}
