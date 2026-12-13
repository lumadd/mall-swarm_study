package com.macro.mall.controller;

import com.macro.mall.common.api.CommonPage;
import com.macro.mall.common.api.CommonResult;
import com.macro.mall.common.api.ResultCode;
import com.macro.mall.dto.CreateBrandRequest;
import com.macro.mall.model.Brand;
import com.macro.mall.service.BrandService;
import jakarta.validation.constraints.Min;
import org.apache.commons.lang3.StringUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Validated
@RestController
@RequestMapping("/brand")
public class BrandController {

    // 构造器注入
    private final BrandService brandService;
    public BrandController(BrandService brandService) {
        this.brandService = brandService;
    }

    @GetMapping("/listAll")
    public List<Brand> listBrand(@RequestParam(required = false) String keyword) {
        if (StringUtils.isEmpty(keyword)) {
            return brandService.getBrands();
        }
        return brandService.getBrandsByName(keyword);
    }

    @GetMapping("/{id}")
    public CommonResult<Brand> getBrand(@PathVariable() Long id) {
        Brand brand = brandService.getBrand(id);
        if (brand == null || brand.getId() == null) {
            return CommonResult.failed("品牌不存在，请重新查询。");
        }
        return CommonResult.success(brand);
    }

    @PostMapping("/create")
    public CommonResult<Brand> createBrand(@Validated @RequestBody CreateBrandRequest request) {
        Brand brand = new Brand();
        brand.setName(request.getName());
        if (brandService.save(brand) == 0) {
            return CommonResult.failed("创建品牌失败，请稍后重试。");
        }
        return CommonResult.success(brand);
    }

    @PostMapping("/update/{id}")
    public CommonResult<Brand> updateBrand(@PathVariable() Long id,@Validated @RequestBody CreateBrandRequest request) {
        Brand brand = brandService.getBrand(id);
        if (brand == null || brand.getId() == null) {
            return CommonResult.failed(ResultCode.VALIDATE_FAILED);
        }
        brand.setName(request.getName());
        if (brandService.updateBrand(brand) == 0) {
            return CommonResult.failed("更新失败，请稍后重试。");
        }
        return CommonResult.success(brand);
    }

    @PostMapping("/delete/{id}")
    public CommonResult<ResultCode> deleteBrand(@PathVariable @Min(value = 1L, message = "品牌id不能为空") Long id) {
        Brand brand = brandService.getBrand(id);
        if (brand == null || brand.getId() == null) {
            return CommonResult.failed(ResultCode.VALIDATE_FAILED);
        }
        if (brandService.deleteBrand(id) == 0) {
            return CommonResult.failed("删除品牌失败，请稍后重试。");
        }
        return CommonResult.success(ResultCode.SUCCESS);
    }

    @RequestMapping(value = "/list", method = RequestMethod.GET)
    @ResponseBody
    public CommonResult<CommonPage<Brand>> getList(@RequestParam(value = "keyword", required = false) String keyword,
                                                      @RequestParam(value = "pageNum", defaultValue = "1") Integer pageNum,
                                                      @RequestParam(value = "pageSize", defaultValue = "5") Integer pageSize) {
        List<Brand> brandList = brandService.getList(keyword, pageNum, pageSize);
        return CommonResult.success(CommonPage.restPage(brandList));
    }
}
