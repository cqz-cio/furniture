package cn.iocoder.yudao.module.crm.api.inquiry;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;
import java.util.Map;

/** Server-to-server exchange. Site and tenant are supplied by the authenticated gateway. */
public interface CrmWebsiteCaseApi {

    record Message(@Positive long id, @NotBlank @Size(max=4000) String text,
                   @Positive long createdAt) {}

    record Cursor(@NotNull @Positive Long clueId, @NotBlank @Size(max=64) String reference,
                  @Pattern(regexp="en|zh-CN") @NotNull String locale,
                  @PositiveOrZero int after, @Size(max=600000) String snapshot,
                  @Valid Message message) {}

    record Update(int version, long createdAt, String kind, Map<String, Object> content) {}

    record Result(Long clueId, String reference, String locale, int version, String status,
                  Long ownerId, String ownerName, Integer activeQuote, Long receivedMessageId,
                  List<Update> updates) {}

    Result exchange(String siteKey, @Valid Cursor cursor);
}
