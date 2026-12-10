package com.lefilmla.back.repository;

import com.lefilmla.back.dto.TitleType;
import com.lefilmla.back.entity.UserTitle;
import com.lefilmla.back.entity.UserTitleStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserTitleRepository extends JpaRepository<UserTitle, UUID> {

	Optional<UserTitle> findByUserIdAndMediaTypeAndTmdbId(UUID userId, TitleType mediaType, long tmdbId);

	List<UserTitle> findByUserIdOrderByUpdatedAtDesc(UUID userId);

	List<UserTitle> findByUserIdAndStatusOrderByUpdatedAtDesc(UUID userId, UserTitleStatus status);
}
