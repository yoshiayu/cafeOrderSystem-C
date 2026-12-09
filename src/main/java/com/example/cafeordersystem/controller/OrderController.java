package com.example.cafeordersystem.controller;

import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpSession;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Valid;
import jakarta.validation.Validator;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.example.cafeordersystem.entity.Order;
import com.example.cafeordersystem.entity.OrderItem;
import com.example.cafeordersystem.form.OrderForm;
import com.example.cafeordersystem.model.Cart;
import com.example.cafeordersystem.service.CartService;
import com.example.cafeordersystem.service.OrderPreparationService;
import com.example.cafeordersystem.service.OrderService;

@Controller
public class OrderController {

	// =====================================
	// Session属性名
	// =====================================

	private static final String CHECKOUT_TOKEN_KEY = "checkoutToken";

	private static final String LAST_ORDER_ID_KEY = "lastOrderId";

	private static final String LAST_ORDER_TOKEN_KEY = "lastOrderToken";

	// =====================================
	// DI
	// =====================================

	private final CartService cartService;

	private final OrderPreparationService orderPreparationService;

	private final OrderService orderService;

	private final Validator validator;

	public OrderController(
			CartService cartService,
			OrderPreparationService orderPreparationService,
			OrderService orderService,
			Validator validator) {

		this.cartService = cartService;

		this.orderPreparationService = orderPreparationService;

		this.orderService = orderService;

		this.validator = validator;
	}

	// =====================================
	// 8.10 注文入力画面
	// =====================================

	@GetMapping("/customer/order")
	public String showOrderForm(
			HttpSession session,
			Model model) {

		// カートが空の場合は注文できない

		if (!orderPreparationService.hasCartItems(session)) {

			return "redirect:/customer/cart";
		}

		// 保存済みの注文者情報を取得

		OrderForm draft = orderPreparationService.getDraft(session);

		if (draft == null) {

			draft = new OrderForm();
		}

		model.addAttribute(
				"orderForm",
				draft);

		addCartAttributes(model, session);

		return "customer/order_form";
	}

	// =====================================
	// 8.10 注文者情報の入力チェック
	// =====================================

	@PostMapping("/customer/order/confirm")
	public String validateOrder(
			@Valid @ModelAttribute("orderForm") OrderForm orderForm,
			BindingResult bindingResult,
			HttpSession session,
			Model model) {

		// カートが空なら注文を進めない

		if (!orderPreparationService.hasCartItems(session)) {

			return "redirect:/customer/cart";
		}

		// 入力チェック

		if (bindingResult.hasErrors()) {

			addCartAttributes(model, session);

			return "customer/order_form";
		}

		// 注文者情報をSessionへ保存

		orderPreparationService.saveDraft(
				orderForm,
				session);

		// 新しい確認操作では新しいトークンを使用

		session.removeAttribute(
				CHECKOUT_TOKEN_KEY);

		return "redirect:/customer/order/confirm";
	}

	// =====================================
	// 8.10・8.11 注文確認画面
	// =====================================

	@GetMapping("/customer/order/confirm")
	public String showOrderConfirmation(
			HttpSession session,
			Model model) {

		if (!orderPreparationService.hasCartItems(session)) {

			return "redirect:/customer/cart";
		}

		OrderForm draft = orderPreparationService.getDraft(session);

		if (draft == null) {

			return "redirect:/customer/order";
		}

		// 現在の注文トークンを取得

		Object token = session.getAttribute(CHECKOUT_TOKEN_KEY);

		// 未作成の場合だけ新規生成

		if (!(token instanceof String)) {

			token = UUID.randomUUID().toString();

			session.setAttribute(
					CHECKOUT_TOKEN_KEY,
					token);
		}

		model.addAttribute(
				"orderForm",
				draft);

		model.addAttribute(
				"requestToken",
				token);

		addCartAttributes(model, session);

		return "customer/order_confirm";
	}

	// =====================================
	// 8.11・8.12 注文確定
	// =====================================

	@PostMapping("/customer/order/place")
	public String placeOrder(
			@RequestParam("requestToken") String requestToken,
			Authentication authentication,
			HttpSession session,
			RedirectAttributes redirectAttributes) {

		String username = authentication.getName();

		// ---------------------------------
		// ① 同じ注文POSTの再送信を確認
		// ---------------------------------

		Object lastToken = session.getAttribute(LAST_ORDER_TOKEN_KEY);

		Object lastId = session.getAttribute(LAST_ORDER_ID_KEY);

		if (requestToken.equals(lastToken)
				&& lastId instanceof Long) {

			// すでに保存した注文なので再登録しない

			return "redirect:/customer/order/saved";
		}

		// ---------------------------------
		// ② 現在の注文トークンを照合
		// ---------------------------------

		Object expectedToken = session.getAttribute(CHECKOUT_TOKEN_KEY);

		if (!requestToken.equals(expectedToken)) {

			redirectAttributes.addFlashAttribute(
					"orderError",
					"注文リクエストが無効です。"
							+ "確認画面からやり直してください。");

			return "redirect:/customer/order/confirm";
		}

		// ---------------------------------
		// ③ カートの存在確認
		// ---------------------------------

		if (!orderPreparationService.hasCartItems(session)) {

			return "redirect:/customer/cart";
		}

		// ---------------------------------
		// ④ 注文者情報の取得
		// ---------------------------------

		OrderForm draft = orderPreparationService.getDraft(session);

		if (draft == null) {

			return "redirect:/customer/order";
		}

		// ---------------------------------
		// ⑤ 注文者情報の再検証
		// ---------------------------------

		List<ConstraintViolation<OrderForm>> errors = validator.validate(draft)
				.stream()
				.toList();

		if (!errors.isEmpty()) {

			redirectAttributes.addFlashAttribute(
					"orderError",
					"注文者情報を再確認してください。");

			return "redirect:/customer/order";
		}

		// ---------------------------------
		// ⑥ カート取得
		// ---------------------------------

		Cart cart = cartService.getCart(session);

		try {

			// ---------------------------------
			// ⑦ PostgreSQLへ注文を保存
			// ---------------------------------

			Order savedOrder = orderService.placeOrder(
					draft,
					cart,
					username,
					requestToken);

			// ---------------------------------
			// ⑧ 保存成功後のSession処理
			// ---------------------------------

			completeSuccessfulOrder(
					session,
					savedOrder.getId(),
					requestToken);

			// ---------------------------------
			// ⑨ 注文完了画面へ
			// ---------------------------------

			return "redirect:/customer/order/saved";

		} catch (DataIntegrityViolationException ex) {

			// ---------------------------------
			// 同じトークンの保存済み注文を確認
			// ---------------------------------

			Order existing = orderService
					.findOwnedOrderByToken(
							requestToken,
							username);

			if (existing != null) {

				// 保存済み注文が確認できた場合
				// 再登録せず、成功後のSession処理へ

				completeSuccessfulOrder(
						session,
						existing.getId(),
						requestToken);

				return "redirect:/customer/order/saved";
			}

			// 保存されていなければカートは保持

			redirectAttributes.addFlashAttribute(
					"orderError",
					"注文を保存できませんでした。"
							+ "入力内容をご確認ください。");

			return "redirect:/customer/order/confirm";

		} catch (IllegalStateException ex) {

			// 業務チェックに失敗
			// カートも注文者情報も削除しない

			redirectAttributes.addFlashAttribute(
					"orderError",
					ex.getMessage());

			return "redirect:/customer/order/confirm";
		}
	}

	// =====================================
	// 8.12 注文完了画面
	// =====================================

	@GetMapping("/customer/order/saved")
	public String showSavedOrder(
			Authentication authentication,
			HttpSession session,
			Model model) {

		// 最後に保存した注文IDを取得

		Object value = session.getAttribute(LAST_ORDER_ID_KEY);

		if (!(value instanceof Long orderId)) {

			return "redirect:/customer/cart";
		}

		Order order;

		try {

			// ログインユーザー自身の注文か確認

			order = orderService.getOrderForCustomer(
					orderId,
					authentication.getName());

		} catch (IllegalStateException ex) {

			return "redirect:/customer/cart";
		}

		// 保存済みの注文明細を取得

		List<OrderItem> items = orderService.getOrderItems(order.getId());

		model.addAttribute(
				"order",
				order);

		model.addAttribute(
				"orderItems",
				items);

		return "customer/order_saved";
	}

	// =====================================
	// 8.12 保存成功後のSession処理
	// =====================================

	private void completeSuccessfulOrder(
			HttpSession session,
			Long orderId,
			String requestToken) {

		// 注文完了画面の表示に使用する

		session.setAttribute(
				LAST_ORDER_ID_KEY,
				orderId);

		// 同じ注文リクエストの再送信対策

		session.setAttribute(
				LAST_ORDER_TOKEN_KEY,
				requestToken);

		// カートを初期化

		cartService.clearCart(session);

		// 注文者情報の下書きを削除

		orderPreparationService.clearDraft(session);

		// 使用済みトークンを削除

		session.removeAttribute(
				CHECKOUT_TOKEN_KEY);
	}

	// =====================================
	// 共通のカート情報設定処理
	// =====================================

	private void addCartAttributes(
			Model model,
			HttpSession session) {

		Cart cart = cartService.getCart(session);

		model.addAttribute(
				"cartItems",
				cart.getItems());

		model.addAttribute(
				"itemCount",
				cart.getItemCount());

		model.addAttribute(
				"totalQuantity",
				cart.getTotalQuantity());

		model.addAttribute(
				"totalAmount",
				cart.getTotalAmount());
	}
}