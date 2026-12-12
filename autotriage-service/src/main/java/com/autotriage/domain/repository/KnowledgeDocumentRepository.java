package com.autotriage.domain.repository;

import com.autotriage.domain.KnowledgeDocumentEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository("domainKnowledgeDocumentRepository")
public interface KnowledgeDocumentRepository extends JpaRepository<KnowledgeDocumentEntity, Long> {

    List<KnowledgeDocumentEntity> findByDocType(String docType);

    @Query(value = """
            SELECT * FROM knowledge_document 
            WHERE LOWER(title) LIKE LOWER(CONCAT('%', :query, '%')) 
               OR LOWER(content) LIKE LOWER(CONCAT('%', :query, '%'))
            ORDER BY id ASC
            LIMIT 5
            """, nativeQuery = true)
    List<KnowledgeDocumentEntity> searchByKeyword(@Param("query") String query);

    @Query(value = """
            SELECT * FROM knowledge_document 
            WHERE jsonb_exists(metadata -> 'tags', :tag)
            """, nativeQuery = true)
    List<KnowledgeDocumentEntity> findByTag(@Param("tag") String tag);
}
