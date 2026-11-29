package com.moodeng.ezshop;

import com.moodeng.ezshop.constant.ItemStatus;
import com.moodeng.ezshop.constant.Role;
import com.moodeng.ezshop.entity.Category;
import com.moodeng.ezshop.entity.Item;
import com.moodeng.ezshop.entity.User;
import com.moodeng.ezshop.repository.CategoryRepository;
import com.moodeng.ezshop.repository.ItemRepository;
import com.moodeng.ezshop.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MyItemSearchIntegrationTests {

    private static final String SELLER_EMAIL = "seller-search@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeEach
    void setUp() {
        User seller = userRepository.save(user(SELLER_EMAIL));
        User otherSeller = userRepository.save(user("other-search@example.com"));
        Category produce = categoryRepository.save(Category.builder().name("produce").build());
        Category bakery = categoryRepository.save(Category.builder().name("bakery").build());

        itemRepository.saveAll(List.of(
                item("produce-1", seller, produce),
                item("produce-2", seller, produce),
                item("produce-3", seller, produce),
                item("bakery-1", seller, bakery),
                item("other-produce", otherSeller, produce)
        ));
        itemRepository.flush();
        entityManager.clear();
    }

    @Test
    @WithMockUser(username = SELLER_EMAIL, roles = "SELLER")
    void myItemsIncludeCategoryNameAndFilteredPaginationTotals() throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.setStatisticsEnabled(true);
        statistics.clear();

        try {
            mockMvc.perform(get("/item/my")
                            .param("categoryName", "produce")
                            .param("page", "2")
                            .param("perPage", "1"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.success").value(true))
                    .andExpect(jsonPath("$.data.items.length()").value(1))
                    .andExpect(jsonPath("$.data.items[0].categoryName").value("produce"))
                    .andExpect(jsonPath("$.data.pagination.page").value(2))
                    .andExpect(jsonPath("$.data.pagination.perPage").value(1))
                    .andExpect(jsonPath("$.data.pagination.totalPage").value(3))
                    .andExpect(jsonPath("$.data.pagination.totalCount").value(3))
                    .andExpect(jsonPath("$.data.pagination.hasNext").value(true))
                    .andExpect(jsonPath("$.data.pagination.hasPrev").value(true));

            assertThat(statistics.getPrepareStatementCount()).isEqualTo(2);
        } finally {
            statistics.setStatisticsEnabled(false);
        }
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

    private static Item item(String name, User seller, Category category) {
        return Item.builder()
                .name(name)
                .status(ItemStatus.ACTIVE)
                .stockQuantity(10)
                .price(1_000)
                .user(seller)
                .category(category)
                .build();
    }
}
