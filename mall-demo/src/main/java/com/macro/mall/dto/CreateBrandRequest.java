package com.macro.mall.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.NoArgsConstructor;

@NoArgsConstructor
@Data
public class CreateBrandRequest {

    @NotBlank(message = "品牌名不能为空")
    private String name;

}
