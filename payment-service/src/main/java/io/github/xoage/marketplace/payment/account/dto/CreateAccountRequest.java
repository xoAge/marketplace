package io.github.xoage.marketplace.payment.account.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateAccountRequest(
        @NotBlank @Size(max = 64) String ownerId,
        @NotBlank @Pattern(regexp = "^[A-Z]{3}$", message = "должен быть кодом из 3 заглавных букв, например RUB")
        String currency
) { }
