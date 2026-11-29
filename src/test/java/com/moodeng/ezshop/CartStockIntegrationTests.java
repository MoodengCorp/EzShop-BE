package com.moodeng.ezshop;

import com.moodeng.ezshop.constant.ItemStatus;
import com.moodeng.ezshop.constant.Role;
import com.moodeng.ezshop.entity.CartItem;
import com.moodeng.ezshop.entity.Category;
import com.moodeng.ezshop.entity.Item;
import com.moodeng.ezshop.entity.User;
import com.moodeng.ezshop.repository.CartItemRepository;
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

import jakarta.persistence.EntityManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CartStockIntegrationTests {

    private static final String BUYER_EMAIL = "cart-buyer@example.com";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ItemRepository itemRepository;

    @Autowired
    private CartItemRepository cartItemRepository;

    @Autowired
    private EntityManager entityManager;

    private Item stockTwoItem;
    private Item soldOutItem;
    private Item zeroStockItem;

    @BeforeEach
    void setUp() {
        Category category = categoryRepository.save(Category.builder().name("cart-stock-category").build());
        User seller = userRepository.save(user("cart-seller@example.com", Role.SELLER));
        userRepository.save(user(BUYER_EMAIL, Role.USER));

        stockTwoItem = itemRepository.save(item("stock-two", ItemStatus.ACTIVE, 2, seller, category));
        soldOutItem = itemRepository.save(item("sold-out", ItemStatus.SOLDOUT, 0, seller, category));
        zeroStockItem = itemRepository.save(item("zero-stock", ItemStatus.ACTIVE, 0, seller, category));
        itemRepository.flush();
    }

    @Test
    @WithMockUser(username = BUYER_EMAIL, roles = "USER")
    void soldOutItemIsRejectedWithoutCreatingCartItem() throws Exception {
        add(soldOutItem.getId(), 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("ITEM_NOT_FOR_SALE"));

        assertThat(cartItemRepository.count()).isZero();
    }

    @Test
    @WithMockUser(username = BUYER_EMAIL, roles = "USER")
    void zeroStockItemIsRejectedWithoutCreatingCartItem() throws Exception {
        add(zeroStockItem.getId(), 1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("OUT_OF_STOCK"));

        assertThat(cartItemRepository.count()).isZero();
    }

    @Test
    @WithMockUser(username = BUYER_EMAIL, roles = "USER")
    void omittedAndNonPositiveQuantitiesAreRejectedWithoutCreatingCartItem() throws Exception {
        addRaw("{\"itemId\":" + stockTwoItem.getId() + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("BAD_REQUEST"));
        add(stockTwoItem.getId(), 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("BAD_REQUEST"));
        add(stockTwoItem.getId(), -1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("BAD_REQUEST"));
        add(zeroStockItem.getId(), 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("BAD_REQUEST"));

        assertThat(cartItemRepository.count()).isZero();
    }

    @Test
    @WithMockUser(username = BUYER_EMAIL, roles = "USER")
    void exactAvailableStockCanBeAdded() throws Exception {
        add(stockTwoItem.getId(), 2)
                .andExpect(status().isOk());
        flushAndClear();

        CartItem cartItem = cartItemRepository.findAll().get(0);
        assertThat(cartItem.getItem().getId()).isEqualTo(stockTwoItem.getId());
        assertThat(cartItem.getQuantity()).isEqualTo(2);

        mockMvc.perform(get("/cart"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].stockQuantity").value(2))
                .andExpect(jsonPath("$.data.items[0].itemStatus").value("ACTIVE"));
    }

    @Test
    @WithMockUser(username = BUYER_EMAIL, roles = "USER")
    void quantityUpdateCannotExceedStockAndDoesNotPersistRejectedValue() throws Exception {
        add(stockTwoItem.getId(), 1)
                .andExpect(status().isOk());
        flushAndClear();
        Long cartItemId = cartItemRepository.findAll().get(0).getId();

        update(cartItemId, 3)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("OUT_OF_STOCK"));

        assertThat(cartItemRepository.findById(cartItemId).orElseThrow().getQuantity()).isEqualTo(1);
    }

    @Test
    @WithMockUser(username = BUYER_EMAIL, roles = "USER")
    void exactAvailableStockCanBeSetByQuantityUpdate() throws Exception {
        add(stockTwoItem.getId(), 1)
                .andExpect(status().isOk());
        flushAndClear();
        Long cartItemId = cartItemRepository.findAll().get(0).getId();

        update(cartItemId, 2)
                .andExpect(status().isOk());

        assertThat(cartItemRepository.findById(cartItemId).orElseThrow().getQuantity()).isEqualTo(2);
    }

    @Test
    @WithMockUser(username = BUYER_EMAIL, roles = "USER")
    void quantityUpdateRejectsItemThatIsNoLongerForSaleWithoutChangingCartItem() throws Exception {
        add(stockTwoItem.getId(), 1)
                .andExpect(status().isOk());
        flushAndClear();
        Long cartItemId = cartItemRepository.findAll().get(0).getId();

        itemRepository.findById(stockTwoItem.getId()).orElseThrow().setStatus(ItemStatus.SOLDOUT);
        flushAndClear();

        update(cartItemId, 2)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("ITEM_NOT_FOR_SALE"));

        assertThat(cartItemRepository.findById(cartItemId).orElseThrow().getQuantity()).isEqualTo(1);
    }

    @Test
    @WithMockUser(username = BUYER_EMAIL, roles = "USER")
    void omittedAndNonPositiveQuantityUpdatesAreRejectedWithoutChangingCartItem() throws Exception {
        add(stockTwoItem.getId(), 1)
                .andExpect(status().isOk());
        flushAndClear();
        Long cartItemId = cartItemRepository.findAll().get(0).getId();

        updateRaw("{\"cartItemId\":" + cartItemId + "}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("BAD_REQUEST"));
        update(cartItemId, 0)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("BAD_REQUEST"));
        update(cartItemId, -1)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.type").value("BAD_REQUEST"));

        assertThat(cartItemRepository.findById(cartItemId).orElseThrow().getQuantity()).isEqualTo(1);
    }

    private org.springframework.test.web.servlet.ResultActions add(Long itemId, int quantity) throws Exception {
        return addRaw("{\"itemId\":" + itemId + ",\"quantity\":" + quantity + "}");
    }

    private org.springframework.test.web.servlet.ResultActions addRaw(String body) throws Exception {
        return mockMvc.perform(post("/cart")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private org.springframework.test.web.servlet.ResultActions update(Long cartItemId, int quantity) throws Exception {
        return updateRaw("{\"cartItemId\":" + cartItemId + ",\"quantity\":" + quantity + "}");
    }

    private org.springframework.test.web.servlet.ResultActions updateRaw(String body) throws Exception {
        return mockMvc.perform(patch("/cart")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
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

    private static Item item(String name, ItemStatus status, int stockQuantity, User seller, Category category) {
        return Item.builder()
                .name(name)
                .status(status)
                .stockQuantity(stockQuantity)
                .price(1_000)
                .user(seller)
                .category(category)
                .build();
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
