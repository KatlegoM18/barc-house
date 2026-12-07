package barchouse_backend.repository;

import barchouse_backend.entity.Document;
import barchouse_backend.entity.DocumentAudience;
import barchouse_backend.entity.DocumentReview;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DocumentRepository extends JpaRepository<Document, Long> {

    List<Document> findByApplicantIdOrderByUploadedAtDesc(Long applicantId);

    List<Document> findByResidentIdOrderByUploadedAtDesc(Long residentId);

    List<Document> findByAudienceOrderByUploadedAtDesc(DocumentAudience audience);

    List<Document> findByReplyToId(Long documentId);

    List<Document> findByFromBarcHouseFalseAndReviewOrderByUploadedAtDesc(DocumentReview review);
}
