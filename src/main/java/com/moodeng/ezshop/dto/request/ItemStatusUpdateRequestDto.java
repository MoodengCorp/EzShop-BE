package com.moodeng.ezshop.dto.request;

import com.moodeng.ezshop.constant.ItemStatus;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.util.StringUtils;

@Getter
@Setter
@NoArgsConstructor
public class ItemStatusUpdateRequestDto {

    private String itemStatus;

    public ItemStatus toItemStatus() {
        if (!StringUtils.hasText(itemStatus)) {
            throw new IllegalArgumentException("상품 상태는 필수입니다.");
        }

        try {
            return ItemStatus.valueOf(itemStatus);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("유효하지 않은 상품 상태입니다.");
        }
    }
}
