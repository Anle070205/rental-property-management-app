package com.roomcare.backend.repository;

import com.roomcare.backend.entity.*;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UploadedImageRepository extends JpaRepository<UploadedImage, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UploadedImage u where u.id = :id")
    Optional<UploadedImage> lockById(@Param("id") String id);

    @Query("select r from Room r where r.imageUrl = :url")
    List<Room> rooms(@Param("url") String url);

    @Query("select i from Incident i where i.imageUrl = :url")
    List<Incident> incidents(@Param("url") String url);

    @Query("select i from Invoice i where i.paymentProofUrl = :url")
    List<Invoice> invoices(@Param("url") String url);

    @Query("select g from GuestStay g where g.frontImageUrl = :url or g.backImageUrl = :url")
    List<GuestStay> stays(@Param("url") String url);

    String UNREFERENCED = """
            not exists (select r.id from Room r where r.imageUrl = concat('/api/images/', u.id))
            and not exists (select i.id from Incident i where i.imageUrl = concat('/api/images/', u.id))
            and not exists (select v.id from Invoice v where v.paymentProofUrl = concat('/api/images/', u.id))
            and not exists (select g.id from GuestStay g where g.frontImageUrl = concat('/api/images/', u.id)
                     or g.backImageUrl = concat('/api/images/', u.id))
            """;

    @Query("select u.id from UploadedImage u where u.createdAt < :before and " + UNREFERENCED + " order by u.createdAt")
    List<String> orphanIds(@Param("before") Instant before, Pageable page);

    @Query("select count(u) from UploadedImage u where u.id = :id and " + UNREFERENCED)
    long countUnreferenced(@Param("id") String id);
}
