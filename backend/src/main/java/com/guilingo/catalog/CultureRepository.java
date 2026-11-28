package com.guilingo.catalog;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CultureRepository extends JpaRepository<CultureEntity, String> {
}
