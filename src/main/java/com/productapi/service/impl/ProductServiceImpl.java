package com.productapi.service.impl;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.productapi.dto.ProductDTO;
import com.productapi.exception.InvalidUpstreamResponseException;
import com.productapi.feignclients.ProductFeignClient;
import com.productapi.list.ProductList;
import com.productapi.service.ProductService;

import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class ProductServiceImpl implements ProductService {

	@Autowired
	private ProductFeignClient productFeignClient;

	@Override
	public Optional<List<ProductDTO>> getProducts() {
		log.info("Call ProductServiceImpl.getProducts ");

		ProductList list = productFeignClient.getProducts();

		var seenIds = new HashSet<Long>();
		if (list == null || list.getProducts() == null || list.getProducts().stream().anyMatch(p -> !validProduct(p) || !seenIds.add(p.id()))) {
			throw new InvalidUpstreamResponseException();
		}
		List<ProductDTO> productList = list.getProducts();

		Optional<List<ProductDTO>> product = Optional.of(productList);

		return product;
	}

	@Override
	public Optional<ProductDTO> getById(Long id) {
		log.info("Call ProductServiceImpl.getById ");

		ProductDTO product = productFeignClient.getById(id);

		if (!validProduct(product) || product.id() != id) {
			throw new InvalidUpstreamResponseException();
		}
		return Optional.of(product);
	}

	@Override
	public Optional<ProductDTO> addproduct(ProductDTO productDTO) {
		log.info("Call ProductServiceImpl.addproduct ");

		ProductDTO product = productFeignClient.addProduct(productDTO);

		if (!validProduct(product)) {
			throw new InvalidUpstreamResponseException();
		}
		return Optional.of(product);
	}

	@Override
	public Optional<ProductDTO> updateProduct(Long id, ProductDTO productDTO) {
		log.info("Call ProductServiceImpl.updateProduct ");

		ProductDTO product = productFeignClient.updateProduct(id, productDTO);

		if (!validProduct(product) || product.id() != id) {
			throw new InvalidUpstreamResponseException();
		}
		return Optional.of(product);
	}

	@Override
	public Optional<ProductDTO> deleteProduct(Long id) {
		log.info("Call ProductServiceImpl.deleteProduct ");

		ProductDTO product = productFeignClient.deleteProduct(id);

		if (!validProduct(product) || product.id() != id) {
			throw new InvalidUpstreamResponseException();
		}
		return Optional.of(product);
	}


    // Preserve legacy optional/zero-default fields, but reject impossible decoded values.
    private static boolean validProduct(ProductDTO product) {
        return product != null && product.id() > 0 && Double.isFinite(product.price()) && product.price() >= 0
                && Double.isFinite(product.discountPercentage()) && product.discountPercentage() >= 0
                && product.discountPercentage() <= 100 && Double.isFinite(product.rating()) && product.rating() >= 0
                && product.stock() >= 0;
    }
}
