package es.adri.demo.repository;

import es.adri.demo.model.InstagramPublication;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InstagramPublicationRepository extends JpaRepository<InstagramPublication, Long> {

    Optional<InstagramPublication> findByDedupeKey(String dedupeKey);

    /** Anti-doble-publicación: ¿ya salió esta historia (mismo prefijo)? */
    boolean existsByDedupeKeyStartingWithAndStatus(String dedupeKeyPrefix,
                                                  InstagramPublication.Status status);

    boolean existsByDedupeKeyStartingWithAndStatusIn(String dedupeKeyPrefix,
                                                     java.util.Collection<InstagramPublication.Status> statuses);

    List<InstagramPublication> findTop50ByOrderByCreatedAtDesc();

    /** Registros automáticos en un estado, para descartar dry-runs caducados. */
    List<InstagramPublication> findByStatusAndDedupeKeyStartingWith(
            InstagramPublication.Status status, String dedupeKeyPrefix);
}
