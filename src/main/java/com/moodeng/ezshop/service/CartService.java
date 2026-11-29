package com.moodeng.ezshop.service;

import com.moodeng.ezshop.dto.request.AddToCartRequestDto;
import com.moodeng.ezshop.dto.request.DeleteCartItemsRequestDto;
import com.moodeng.ezshop.dto.request.UpdateCartQuantityRequestDto;
import com.moodeng.ezshop.dto.response.CartItemResponseDto;
import com.moodeng.ezshop.dto.response.CartResponseDto;
import com.moodeng.ezshop.dto.response.ResponseCode;
import com.moodeng.ezshop.constant.ItemStatus;
import com.moodeng.ezshop.entity.Cart;
import com.moodeng.ezshop.entity.CartItem;
import com.moodeng.ezshop.entity.Item;
import com.moodeng.ezshop.entity.User;
import com.moodeng.ezshop.exception.BusinessLogicException;
import com.moodeng.ezshop.repository.CartItemRepository;
import com.moodeng.ezshop.repository.CartRepository;
import com.moodeng.ezshop.repository.ItemRepository;
import com.moodeng.ezshop.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartRepository cartRepository;
    private final ItemRepository itemRepository;
    private final CartItemRepository cartItemRepository;
    private final UserRepository userRepository;

    // 장바구니 조회
    @Transactional
    public CartResponseDto getCart(String userEmail) {
        Cart cart = getOrCreateCart(userEmail);
        List<CartItemResponseDto> itemDtos = cart.getItems().stream()
                .map(cartItem -> CartItemResponseDto.builder()
                        .cartItemId(cartItem.getId()) // cartItemId 추가함
                        .itemId(cartItem.getItem().getId())
                        .deliveryType(cartItem.getItem().getDeliveryType()) // deliveryType 추가
                        .name(cartItem.getItem().getName())
                        .thumbnailUrl(cartItem.getItem().getThumbnailUrl())
                        .price(cartItem.getItem().getPrice())
                        .quantity(cartItem.getQuantity())
                        .stockQuantity(cartItem.getItem().getStockQuantity())
                        .itemStatus(cartItem.getItem().getStatus())
                        .build()
                )
                .toList();

        // 전체 아이템 항목 갯수
        int totalCount = cart.getItems().size();

        // 장바구니 내 상품 합계금액
        int totalPrice = cart.getItems().stream()
                .mapToInt(cartItem -> cartItem.getItem().getPrice() * cartItem.getQuantity())
                .sum();

        return CartResponseDto.builder()
                .cartId(cart.getId())
                .totalCount(totalCount)
                .totalPrice(totalPrice)
                .items(itemDtos)
                .build();
    }

    // 장바구니 담기
    @Transactional
    public void addToCart(String userEmail, AddToCartRequestDto addToCartRequestDto) {
        Cart cart = getOrCreateCart(userEmail);

        // 이미 상품 있는지 체크
        boolean isAlreadyInCart = cart.getItems().stream()
                .anyMatch(cartItem -> cartItem.getItem().getId().equals(addToCartRequestDto.getItemId()));

        // 이미 있다면 예외 발생
        if (isAlreadyInCart) {
            throw new BusinessLogicException(ResponseCode.BAD_REQUEST, "이미 장바구니에 담긴 상품입니다.");
        }

        // 없으면 상품 조회 후 장바구니에 담기
        Item item = itemRepository.findById(addToCartRequestDto.getItemId())
                .orElseThrow(() ->
                        new BusinessLogicException(ResponseCode.NOT_FOUND, "상품을 찾을 수 없습니다."));

        validatePurchasableQuantity(item, addToCartRequestDto.getQuantity());

        CartItem newCartItem = CartItem.builder()
                .cart(cart)
                .item(item)
                .quantity(addToCartRequestDto.getQuantity())
                .build();

        cartItemRepository.save(newCartItem);
    }

    // 장바구니 수량 변경
    @Transactional
    public void updateCartItemQuantity(String userEmail, UpdateCartQuantityRequestDto updateCartQuantityRequestDto) {
        Cart cart = cartRepository.findByUserEmail(userEmail)
                .orElseThrow(() ->
                        new BusinessLogicException(ResponseCode.NOT_FOUND, "장바구니가 존재하지 않습니다."));

        CartItem cartItem = cart.getItems().stream()
                .filter(ci -> ci.getId().equals(updateCartQuantityRequestDto.getCartItemId()))
                .findFirst()
                .orElseThrow(() ->
                        new BusinessLogicException(ResponseCode.NOT_FOUND, "장바구니 상품을 찾을 수 없습니다."));

        validatePurchasableQuantity(cartItem.getItem(), updateCartQuantityRequestDto.getQuantity());
        cartItem.setQuantity(updateCartQuantityRequestDto.getQuantity());

    }

    // 장바구니 내 아이템 삭제
    @Transactional
    public void deleteCartItems(String userEmail, DeleteCartItemsRequestDto deleteCartItemsRequestDto) {
        Cart cart = cartRepository.findByUserEmail(userEmail)
                .orElseThrow(() ->
                        new BusinessLogicException(ResponseCode.NOT_FOUND, "장바구니가 존재하지 않습니다."));

        // cartItemId 집합 생성
        Set<Long> targetIds = new HashSet<>(deleteCartItemsRequestDto.getCartItemIds());

        // 유저 장바구니에 속한 CartItem만 필터
        List<CartItem> toDelete = cart.getItems().stream()
                .filter(cartItem -> targetIds.contains(cartItem.getId()))
                .toList();

        if(toDelete.isEmpty()) {
            throw new BusinessLogicException(ResponseCode.NOT_FOUND, "삭제할 장바구니 상품을 찾을 수 없습니다.");
        }

        cart.getItems().removeAll(toDelete);
    }

    // 장바구니 조회나 물건 담기 할 때 장바구니가 없을 경우 생성함
    private Cart getOrCreateCart(String userEmail) {
        return cartRepository.findByUserEmail(userEmail)
                .orElseGet(() -> {
                    // 1. 유저 조회하기
                    User user = userRepository.findByEmail(userEmail)
                            .orElseThrow(() ->
                                    new BusinessLogicException(ResponseCode.NOT_FOUND, "사용자를 찾을 수 없습니다."));

                    // 2. 카트 생성
                    Cart cart = Cart.builder()
                            .user(user)
                            .build();

                    // 3. 저장 후 반환
                    return cartRepository.save(cart);
                });
    }

    private void validatePurchasableQuantity(Item item, Integer quantity) {
        if (item.getStatus() != ItemStatus.ACTIVE) {
            throw new BusinessLogicException(ResponseCode.ITEM_NOT_FOR_SALE);
        }
        if (quantity == null || quantity <= 0) {
            throw new BusinessLogicException(ResponseCode.BAD_REQUEST, "수량은 1 이상이어야 합니다.");
        }
        if (item.getStockQuantity() == null || item.getStockQuantity() <= 0 || item.getStockQuantity() < quantity) {
            throw new BusinessLogicException(ResponseCode.OUT_OF_STOCK);
        }
    }

}
