package com.macro.mall.service;

import com.macro.mall.model.Brand;

import java.util.List;

public interface BrandService {

    List<Brand> getBrands();

    Brand getBrand(Long id);

    int save(Brand brand);

    List<Brand> getBrandsByName(String name);

    int updateBrand(Brand brand);

    int deleteBrand(Long id);

    List<Brand> getList(String keyword, Integer page, Integer pageSize);
}
