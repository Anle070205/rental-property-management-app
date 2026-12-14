package com.roomcare.backend.repository;

import com.roomcare.backend.entity.ContractRenewalRequest;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ContractRenewalRequestRepository extends JpaRepository<ContractRenewalRequest, Long> {
    Optional<ContractRenewalRequest> findByRequestKey(String requestKey);

    Optional<ContractRenewalRequest> findFirstByPendingContractId(Long contractId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ContractRenewalRequest r where r.id = :id")
    Optional<ContractRenewalRequest> findByIdForUpdate(@Param("id") Long id);

    @Query("select r from ContractRenewalRequest r join fetch r.contract c " +
            "join fetch c.room room join fetch c.property property " +
            "join fetch r.tenant tenant left join fetch tenant.user tenantUser " +
            "join fetch r.landlord landlord left join fetch r.renewalContract renewal " +
            "where r.landlord.id = :landlordId order by r.createdAt desc, r.id desc")
    List<ContractRenewalRequest> findAllForLandlord(@Param("landlordId") Long landlordId);

    @Query("select r from ContractRenewalRequest r join fetch r.contract c " +
            "join fetch c.room room join fetch c.property property " +
            "join fetch r.tenant tenant left join fetch tenant.user tenantUser " +
            "join fetch r.landlord landlord left join fetch r.renewalContract renewal " +
            "where tenant.user.id = :userId order by r.createdAt desc, r.id desc")
    List<ContractRenewalRequest> findAllForTenantUser(@Param("userId") Long userId);

    @Query("select r from ContractRenewalRequest r join fetch r.contract c " +
            "join fetch c.room room join fetch c.property property " +
            "join fetch r.tenant tenant left join fetch tenant.user tenantUser " +
            "join fetch r.landlord landlord left join fetch r.renewalContract renewal " +
            "where r.id = :id")
    Optional<ContractRenewalRequest> findDetailsById(@Param("id") Long id);
}
