package mz.nodi.admin;

import java.util.*;
import java.io.*;
import java.security.*;
import java.nio.charset.StandardCharsets;
import javax.crypto.*;
import javax.crypto.spec.*;
import javax.imageio.ImageIO;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
public class Applications {
    private final JdbcClient db;
    private final SecretKeySpec key;
    private final SecureRandom rng=new SecureRandom();
    private static final Set<String> TYPES=Set.of("BI","LICENCE","REGISTRATION","PHOTO");

    Applications(JdbcClient db,@Value("${DOCUMENT_SECRET:${JWT_SECRET}}") String secret) throws Exception {
        this.db=db;
        Mac derive=Mac.getInstance("HmacSHA256");
        derive.init(new SecretKeySpec(Base64.getDecoder().decode(secret),"HmacSHA256"));
        key=new SecretKeySpec(derive.doFinal("nodi/documents/v1".getBytes(StandardCharsets.UTF_8)),"AES");
    }

    private byte[] crypt(UUID revision,String kind,byte[] input,boolean seal) {
        try {
            byte[] iv=Arrays.copyOf(input,12);
            if(seal) rng.nextBytes(iv);
            var cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(seal?Cipher.ENCRYPT_MODE:Cipher.DECRYPT_MODE,key,new GCMParameterSpec(128,iv));
            cipher.updateAAD((revision+"/"+kind).getBytes(StandardCharsets.UTF_8));
            if(!seal) return cipher.doFinal(input,12,input.length-12);
            var result=new ByteArrayOutputStream();
            result.writeBytes(iv);
            result.writeBytes(cipher.doFinal(input));
            return result.toByteArray();
        } catch(GeneralSecurityException e) { throw new IllegalStateException("Document unavailable",e); }
    }

    // Reject oversized or invalid images before decoding. Re-encode without EXIF.
    private byte[] jpeg(MultipartFile file) {
        try(var in=ImageIO.createImageInputStream(file.getInputStream())) {
            var reader=ImageIO.getImageReadersByFormatName("JPEG").next();
            try {
                reader.setInput(in);
                if((long)reader.getWidth(0)*reader.getHeight(0)>8000000) throw new ResponseStatusException(BAD_REQUEST);
                var out=new ByteArrayOutputStream();
                if(!ImageIO.write(reader.read(0),"JPEG",out)) throw new ResponseStatusException(BAD_REQUEST);
                return out.toByteArray();
            } finally { reader.dispose(); }
        } catch(IOException|IllegalArgumentException e) { throw new ResponseStatusException(BAD_REQUEST); }
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    @ResponseStatus(CONFLICT)
    void conflict() {}

    @PostMapping(value="/application",consumes="multipart/form-data")
    @Transactional
    public void apply(Principal actor,@RequestParam String plate,@RequestParam String category,
                      @RequestParam Map<String,MultipartFile> files) {
        UUID user=UUID.fromString(actor.getName());
        if(!plate.matches("[A-Z0-9-]{4,16}") || !files.keySet().equals(TYPES)) throw new ResponseStatusException(BAD_REQUEST);
        UUID revision=db.sql("""
            INSERT INTO vehicles(owner_id,plate,category) SELECT ?,?,code FROM categories
            WHERE enabled AND code=? AND NOT EXISTS(SELECT FROM drivers WHERE user_id=? AND approved)
            ON CONFLICT(owner_id) DO UPDATE SET plate=excluded.plate,category=excluded.category,
              submitted=now(),revision=gen_random_uuid(),state='PENDING',reviewed_by=NULL,reviewed_at=NULL,reason=NULL
            WHERE vehicles.state='REJECTED' RETURNING revision
            """).params(user,plate,category,user).query(UUID.class).optional()
            .orElseThrow(()->new ResponseStatusException(CONFLICT));
        for(String kind:TYPES) db.sql("""
            INSERT INTO driver_documents VALUES(?,?,?) ON CONFLICT(owner_id,kind) DO UPDATE SET encrypted=excluded.encrypted
            """).params(user,kind,crypt(revision,kind,jpeg(files.get(kind)),true)).update();
    }

    @GetMapping("/application")
    Map<String,Object> mine(Principal actor) {
        return Map.of("items",db.sql("SELECT state,reason FROM vehicles WHERE owner_id=?")
            .param(UUID.fromString(actor.getName())).query().listOfRows());
    }

    @GetMapping("/admin/applications")
    Map<String,Object> queue() {
        return Map.of("items",db.sql("""
            SELECT revision,plate,category,display_name,submitted,state,reason FROM vehicles JOIN users ON id=owner_id
            ORDER BY (state='PENDING') DESC,submitted DESC
            """).query().listOfRows());
    }

    @GetMapping("/admin/applications/{revision}/{kind}")
    ResponseEntity<byte[]> read(Principal actor,@PathVariable UUID revision,@PathVariable String kind) {
        var bytes=db.sql("""
            SELECT encrypted FROM driver_documents JOIN vehicles USING(owner_id)
            WHERE revision=? AND kind=? AND state='PENDING' AND owner_id<>?
            """).params(revision,kind,UUID.fromString(actor.getName())).query((r,i)->r.getBytes(1)).optional()
            .orElseThrow(()->new ResponseStatusException(NOT_FOUND));
        db.sql("INSERT INTO admin_actions(actor,action,target) VALUES(?,'READ_DOCUMENT',?)")
            .params(UUID.fromString(actor.getName()),revision+"/"+kind).update();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_JPEG)
            .body(crypt(revision,kind,bytes,false));
    }

    record Decision(@NotNull Boolean approve,@NotBlank @Size(max=250) String reason) {}
    @PostMapping("/admin/applications/{revision}")
    @Transactional
    public void review(Principal actor,@PathVariable UUID revision,@Valid @RequestBody Decision input) {
        UUID admin=UUID.fromString(actor.getName());
        String state=input.approve()?"APPROVED":"REJECTED";
        var owner=db.sql("""
            UPDATE vehicles SET state=?,reviewed_by=?,reviewed_at=now(),reason=?
              WHERE revision=? AND state='PENDING' AND owner_id<>?
              AND (SELECT count(*) FROM driver_documents WHERE owner_id=vehicles.owner_id)=4 RETURNING owner_id
            """).params(state,admin,input.reason(),revision,admin).query(UUID.class).optional()
            .orElseThrow(()->new ResponseStatusException(CONFLICT));
        if(input.approve()) {
            db.sql("""
                INSERT INTO drivers(user_id,category,approved) SELECT owner_id,category,true FROM vehicles WHERE owner_id=?
                ON CONFLICT(user_id) DO UPDATE SET approved=true,category=excluded.category
                """).param(owner).update();
            db.sql("INSERT INTO user_roles VALUES(?,'DRIVER') ON CONFLICT DO NOTHING").param(owner).update();
        }
        db.sql("INSERT INTO admin_actions(actor,action,target) VALUES(?,?,?)").params(admin,state,revision.toString()).update();
    }
}
