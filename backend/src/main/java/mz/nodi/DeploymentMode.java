package mz.nodi;

import org.springframework.boot.sql.init.dependency.DependsOnDatabaseInitialization;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
@DependsOnDatabaseInitialization
class DeploymentMode {
    DeploymentMode(JdbcClient db,Environment env) {
        String profile=env.matchesProfiles("local")?"local":"production";
        db.sql("INSERT INTO deployment_mode(mode) VALUES(?) ON CONFLICT DO NOTHING").param(profile).update();
        if(!profile.equals(db.sql("SELECT mode FROM deployment_mode").query(String.class).single()))
            throw new IllegalStateException("Deployment profile does not match database");
    }
}
