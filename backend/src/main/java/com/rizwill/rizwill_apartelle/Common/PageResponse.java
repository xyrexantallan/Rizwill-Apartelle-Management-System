package com.rizwill.rizwill_apartelle.Common;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;

public record PageResponse<T>(
		List<T> content,
		int page,
		int size,
		long totalElements,
		int totalPages
) {

	public static <T> PageResponse<T> from(Page<T> springPage) {
		return new PageResponse<>(
				springPage.getContent(),
				springPage.getNumber(),
				springPage.getSize(),
				springPage.getTotalElements(),
				springPage.getTotalPages()
		);
	}

	public static <S, T> PageResponse<T> from(Page<S> springPage, Function<S, T> mapper) {
		return new PageResponse<>(
				springPage.getContent().stream().map(mapper).toList(),
				springPage.getNumber(),
				springPage.getSize(),
				springPage.getTotalElements(),
				springPage.getTotalPages()
		);
	}
}
