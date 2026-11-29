package com.moodeng.ezshop;

import com.moodeng.ezshop.constant.ItemStatus;
import com.moodeng.ezshop.constant.Role;
import com.moodeng.ezshop.entity.Category;
import com.moodeng.ezshop.entity.Item;
import com.moodeng.ezshop.entity.User;
import com.moodeng.ezshop.repository.CategoryRepository;
import com.moodeng.ezshop.repository.ItemRepository;
import com.moodeng.ezshop.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ItemStatusUpdateIntegrationTests {

    private static final String SELLER_EMAIL = "status-owner@example.com";
    private static final String OTHER_SELLER_EMAIL = "status-other@example.com";
    private static final String THUMBNAIL_URL = "https://example.com/thumbnail.jpg";
    private static final String DETAIL_IMAGE_URL = "https://example.com/detail.jpg";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ItemRepository itemRepository;

    private Item item;

    @BeforeEach
    void setUp() {
        Category category = categoryRepository.save(Category.builder().name("status-category").build());
        User seller = userRepository.save(user(SELLER_EMAIL));
        userRepository.save(user(OTHER_SELLER_EMAIL));

        item = itemRepository.save(Item.builder()
                .name("status-item")
                .status(ItemStatus.ACTIVE)
                .stockQuantity(10)
                .price(1_000)
                .thumbnailUrl(THUMBNAIL_URL)
                .detailImageUrl(DETAIL_IMAGE_URL)
                .user(seller)
                .category(category)
                .build());
        itemRepository.flush();
    }

    @Test
    @WithMockUser(username = SELLER_EMAIL, roles = "SELLER")
    void ownerCanHideAndResumeItemAndListAndCountsFollowWithoutChangingImages() throws Exception {
        updateStatus("HIDDEN")
                .andExpect(status().isOk());

        mockMvc.perform(get("/item/my").param("itemStatus", "HIDDEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].itemId").value(item.getId()))
                .andExpect(jsonPath("$.data.items[0].itemStatus").value("HIDDEN"));

        mockMvc.perform(get("/item/seller/status-counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ALL").value(1))
                .andExpect(jsonPath("$.data.ACTIVE").value(0))
                .andExpect(jsonPath("$.data.HIDDEN").value(1));

        assertStoredItem(ItemStatus.HIDDEN);

        updateStatus("ACTIVE")
                .andExpect(status().isOk());

        mockMvc.perform(get("/item/my").param("itemStatus", "ACTIVE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1))
                .andExpect(jsonPath("$.data.items[0].itemStatus").value("ACTIVE"));

        mockMvc.perform(get("/item/seller/status-counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.ALL").value(1))
                .andExpect(jsonPath("$.data.ACTIVE").value(1))
                .andExpect(jsonPath("$.data.HIDDEN").value(0));

        assertStoredItem(ItemStatus.ACTIVE);
    }

    @Test
    @WithMockUser(username = OTHER_SELLER_EMAIL, roles = "SELLER")
    void anotherSellerCannotChangeItemStatus() throws Exception {
        updateStatus("HIDDEN")
                .andExpect(status().isForbidden());

        assertStoredItem(ItemStatus.ACTIVE);
    }

    @Test
    @WithMockUser(username = SELLER_EMAIL, roles = "SELLER")
    void manualSoldoutStatusIsRejected() throws Exception {
        updateStatus("SOLDOUT")
                .andExpect(status().isBadRequest());

        assertStoredItem(ItemStatus.ACTIVE);
    }

    @Test
    @WithMockUser(username = SELLER_EMAIL, roles = "SELLER")
    void emptyAndUnknownStatusesAreRejected() throws Exception {
        mockMvc.perform(patch("/item/{itemId}/status", item.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());

        updateStatus("DELETED")
                .andExpect(status().isBadRequest());

        assertStoredItem(ItemStatus.ACTIVE);
    }

    private org.springframework.test.web.servlet.ResultActions updateStatus(String status) throws Exception {
        return mockMvc.perform(patch("/item/{itemId}/status", item.getId())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemStatus\":\"" + status + "\"}"));
    }

    private void assertStoredItem(ItemStatus expectedStatus) {
        Item stored = itemRepository.findById(item.getId()).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(expectedStatus);
        assertThat(stored.getThumbnailUrl()).isEqualTo(THUMBNAIL_URL);
        assertThat(stored.getDetailImageUrl()).isEqualTo(DETAIL_IMAGE_URL);
    }

    private static User user(String email) {
        return User.builder()
                .email(email)
                .password("password")
                .name("test-user")
                .phone("010-0000-0000")
                .address("address")
                .addressDetail("address-detail")
                .role(Role.SELLER)
                .build();
    }
}
