package com.example.cafeordersystem.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import com.example.cafeordersystem.type.ProductCategory;

@Entity
@Table(name = "products")
public class Product {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, unique = true, length = 100)
	private String name;

	@Column(nullable = false, length = 500)
	private String description;

	@Column(nullable = false, precision = 10, scale = 2)
	private BigDecimal price;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private ProductCategory category;

	@Column(nullable = false)
	private boolean active;

	@Column(name = "image_path", length = 255)
	private String imagePath;

	protected Product() {

	}

	public Product(String name, String description, BigDecimal price, ProductCategory category) {
		this.name = name;
		this.description = description;
		this.price = price;
		this.category = category;
	}

	public Long getId() {

		return id;
	}

	public String getName() {

		return name;
	}

	public String getDescription() {

		return description;
	}

	public BigDecimal getPrice() {

		return price;
	}

	public ProductCategory getCategory() {

		return category;
	}

	public boolean isActive() {

		return active;
	}

	public String getImagePath() {

		return imagePath;
	}

	// =====================================
	// 8.13 商品情報更新
	// =====================================

	public void updateDetails(
			String name,
			String description,
			BigDecimal price,
			ProductCategory category) {

		this.name = name;

		this.description = description;

		this.price = price;

		this.category = category;
	}

	// =====================================
	// 8.13 販売状態変更
	// =====================================

	public void changeActive(boolean active) {

		this.active = active;
	}
}