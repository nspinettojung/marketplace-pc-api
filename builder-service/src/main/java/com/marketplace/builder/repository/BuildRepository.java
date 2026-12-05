package com.marketplace.builder.repository;

import com.marketplace.builder.model.Build;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BuildRepository extends JpaRepository<Build, String> {

    List<Build> findByOwnerEmailOrderByCreatedAtDesc(String ownerEmail);

    Optional<Build> findByShareToken(String shareToken);
}
