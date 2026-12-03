package com.iyg16260.farmasterrae.repository;

import com.iyg16260.farmasterrae.model.PersistentLogin;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PersistentLoginRepository extends JpaRepository<PersistentLogin, String> {

    void deleteByUsername(String username);
}
