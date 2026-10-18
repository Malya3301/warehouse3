package com.example.warehouse.catalog;

import com.example.warehouse.catalog.repository.BrandRepository;
import com.example.warehouse.catalog.repository.FrameModelRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class FrameModelBrandCodeTest {

    @Autowired
    private BrandRepository brandRepository;

    @Autowired
    private FrameModelRepository frameModelRepository;

    private Brand newBrand() {
        Brand b = new Brand();
        b.setName("Brand " + UUID.randomUUID());
        return brandRepository.save(b);
    }

    @Test
    void sameCodeDifferentBrandsAllowed() {
        Brand brandA = newBrand();
        Brand brandB = newBrand();

        FrameModel m1 = new FrameModel();
        m1.setBrand(brandA);
        m1.setCode("020");
        frameModelRepository.saveAndFlush(m1);

        FrameModel m2 = new FrameModel();
        m2.setBrand(brandB);
        m2.setCode("020");
        assertDoesNotThrow(() -> frameModelRepository.saveAndFlush(m2));
    }

    @Test
    void sameCodeSameBrandRejected() {
        Brand brand = newBrand();

        FrameModel m1 = new FrameModel();
        m1.setBrand(brand);
        m1.setCode("2152");
        frameModelRepository.saveAndFlush(m1);

        FrameModel m2 = new FrameModel();
        m2.setBrand(brand);
        m2.setCode("2152");
        assertThrows(DataIntegrityViolationException.class, () -> frameModelRepository.saveAndFlush(m2));
    }
}
