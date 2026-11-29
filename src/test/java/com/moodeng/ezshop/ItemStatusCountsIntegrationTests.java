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
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ItemStatusCountsIntegrationTests {

    private static final String SELLER_EMAIL = "seller@example.com";
    private static final String EMPTY_SELLER_EMAIL = "empty@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ItemRepository itemRepository;

    private User seller;

    @BeforeEach
    void setUp() {
        Category category = categoryRepository.save(Category.builder().name("test-category").build());
        seller = userRepository.save(user(SELLER_EMAIL, Role.SELLER));
        userRepository.save(user(EMPTY_SELLER_EMAIL, Role.SELLER));
        User otherSeller = userRepository.save(user("other@example.com", Role.SELLER));

        itemRepository.saveAll(List.of(
                item("active-1", ItemStatus.ACTIVE, seller, category),
                item("active-2", ItemStatus.ACTIVE, seller, category),
                item("soldout", ItemStatus.SOLDOUT, seller, category),
                item("other-hidden", ItemStatus.HIDDEN, otherSeller, category)
        ));
        itemRepository.flush();
    }

    @Test
    void groupedJpaQueryCountsOnlyTheRequestedSellersItems() {
        Map<ItemStatus, Long> counts = new EnumMap<>(ItemStatus.class);
        for (Object[] row : itemRepository.countSellerItemsByStatus(seller.getId())) {
            counts.put((ItemStatus) row[0], (Long) row[1]);
        }

        assertThat(counts)
                .containsEntry(ItemStatus.ACTIVE, 2L)
                .containsEntry(ItemStatus.SOLDOUT, 1L)
                .doesNotContainKey(ItemStatus.HIDDEN);
    }

    @Test
    @WithMockUser(username = SELLER_EMAIL, roles = "SELLER")
    void sellerReceivesOwnCountsWithAllAndZeroValues() throws Exception {
        assertStatusCounts("/item/seller/status-counts");
    }

    @Test
    @WithMockUser(username = EMPTY_SELLER_EMAIL, roles = "SELLER")
    void sellerWithoutItemsReceivesAllZeroValues() throws Exception {
        mockMvc.perform(get("/item/seller/status-counts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(4))
                .andExpect(jsonPath("$.data.ALL").value(0))
                .andExpect(jsonPath("$.data.ACTIVE").value(0))
                .andExpect(jsonPath("$.data.SOLDOUT").value(0))
                .andExpect(jsonPath("$.data.HIDDEN").value(0));
    }

    @Test
    @WithMockUser(username = SELLER_EMAIL, roles = "SELLER")
    void singularLegacyPathRemainsCompatible() throws Exception {
        assertStatusCounts("/item/seller/status-count");
    }

    @Test
    @WithMockUser(username = "buyer@example.com", roles = "USER")
    void normalUserCannotAccessSellerCounts() throws Exception {
        mockMvc.perform(get("/item/seller/status-counts"))
                .andExpect(status().isForbidden());
    }

    @Test
    void anonymousUserCannotAccessSellerCounts() throws Exception {
        mockMvc.perform(get("/item/seller/status-counts"))
                .andExpect(status().isUnauthorized());
    }

    private void assertStatusCounts(String path) throws Exception {
        mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.length()").value(4))
                .andExpect(jsonPath("$.data.ALL").value(3))
                .andExpect(jsonPath("$.data.ACTIVE").value(2))
                .andExpect(jsonPath("$.data.SOLDOUT").value(1))
                .andExpect(jsonPath("$.data.HIDDEN").value(0));
    }

    private static User user(String email, Role role) {
        return User.builder()
                .email(email)
                .password("password")
                .name("test-user")
                .phone("010-0000-0000")
                .address("address")
                .addressDetail("address-detail")
                .role(role)
                .build();
    }

    private static Item item(String name, ItemStatus status, User seller, Category category) {
        return Item.builder()
                .name(name)
                .status(status)
                .stockQuantity(status == ItemStatus.SOLDOUT ? 0 : 10)
                .price(1_000)
                .user(seller)
                .category(category)
                .build();
    }
}
