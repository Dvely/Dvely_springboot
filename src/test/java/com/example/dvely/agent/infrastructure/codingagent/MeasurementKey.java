package com.example.dvely.agent.infrastructure.codingagent;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.example.dvely.auth.infrastructure.config.EncryptProperties;
import com.example.dvely.auth.infrastructure.persistence.converter.AesEncryptor;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

/**
 * 측정 하네스가 쓸 Anthropic 키. {@code QEPLOY_IT_ANTHROPIC_API_KEY} 가 있으면 그것을, 없으면 로컬 DB 에 등록된 사용자 키를
 * ({@code QEPLOY_MEASURE_KEY_USER_ID}, 앱과 같은 {@code DB_URL}·{@code DB_USERNAME}·{@code DB_PASSWORD}·{@code ENCRYPT_SECRET})
 * 앱과 같은 복호화로 메모리에서만 꺼낸다. 키를 찍거나 파일에 쓰지 않는다. 키가 없으면 측정을 건너뛴다.
 */
final class MeasurementKey {

    private MeasurementKey() {
    }

    static String anthropic() throws Exception {
        String direct = System.getenv("QEPLOY_IT_ANTHROPIC_API_KEY");
        if (direct != null && !direct.isBlank()) {
            return direct;
        }
        String userId = System.getenv("QEPLOY_MEASURE_KEY_USER_ID");
        assumeTrue(userId != null && userId.matches("\\d+"), "키가 없어 측정을 건너뜁니다.");
        try (Connection connection = DriverManager.getConnection(
                System.getenv("DB_URL"), System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"));
             PreparedStatement select = connection.prepareStatement(
                     "select encrypted_api_key from ai_provider_credentials where user_id = ? and provider = 'ANTHROPIC'")) {
            select.setLong(1, Long.parseLong(userId));
            try (ResultSet rows = select.executeQuery()) {
                assumeTrue(rows.next(), "그 사용자에게 Anthropic 키가 없습니다.");
                String encrypted = rows.getString(1);
                return new AesEncryptor(new EncryptProperties(System.getenv("ENCRYPT_SECRET")))
                        .convertToEntityAttribute(encrypted);
            }
        }
    }
}
