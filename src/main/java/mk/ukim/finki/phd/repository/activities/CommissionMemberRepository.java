package mk.ukim.finki.phd.repository.activities;

import mk.ukim.finki.phd.model.activities.CommissionMember;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CommissionMemberRepository extends JpaRepository<CommissionMember, Long> {

    @Query("""
            select m from CommissionMember m join fetch m.user
            where m.commission.id = :commissionId order by m.id
            """)
    List<CommissionMember> findForCommission(@Param("commissionId") Long commissionId);

    Optional<CommissionMember> findByCommissionIdAndUserId(Long commissionId, Long userId);
}
