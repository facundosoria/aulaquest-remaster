package com.aulaquest.roadmap.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.aulaquest.roadmap.domain.rules.Rule;
import com.aulaquest.roadmap.domain.rules.RuleParser;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

/**
 * Un nodo del camino: de contenido (título, descripción y enlace) o de desafío (además, el desafío). El tipo, el
 * desafío y el camino no cambian; la sección sí (mover el nodo). Lo mismo que los {@code CHECK} de
 * {@code roadmap_node}: un nodo de desafío tiene desafío y uno de contenido no; la política {@code RECOVERY} es solo de
 * un nodo de desafío ({@code services/roadmap/src/main/java/com/utn/tpi/roadmap/entities/NodeEntity.java:83-86}).
 * Los textos llegan revisados por {@code RoadmapLimits} y la regla por {@code RuleParser}.
 *
 * <p><i>Cambia</i>: sin fecha de fin ni obligatoriedad propias ({@code NodeEntity.java:80-81}, {@code :100-102}): el
 * cierre y la obligatoriedad son del desafío.
 */
@Entity(name = "RoadmapNode")
@Table(name = "roadmap_node")
public class Node {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	@Column(name = "roadmap_id", nullable = false, updatable = false)
	private UUID roadmapId;

	@Column(name = "section_id", nullable = false)
	private UUID sectionId;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, updatable = false, length = 10)
	private NodeType type;

	@Column(nullable = false, length = 80)
	private String title;

	@Column(columnDefinition = "text")
	private String description;

	@Column(name = "resource_url", length = 2000)
	private String resourceUrl;

	@Column(name = "challenge_id", updatable = false)
	private UUID challengeId;

	@Enumerated(EnumType.STRING)
	@Column(name = "lives_policy", nullable = false, length = 10)
	private LivesPolicy livesPolicy;

	@Column(nullable = false)
	private int position;

	@Column(name = "available_from")
	private Instant availableFrom;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(columnDefinition = "jsonb")
	private String rule;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	protected Node() {
	}

	/** Lo que se puede cambiar de un nodo: todo menos el tipo, el desafío y el camino. */
	public record Content(UUID sectionId, String title, String description, String resourceUrl, LivesPolicy livesPolicy,
			int position, Instant availableFrom, Rule.Group rule) {
	}

	/**
	 * @param challengeId el desafío, solo y siempre con {@link NodeType#CHALLENGE}
	 * @throws IllegalArgumentException si el tipo, el desafío y la política no van juntos (como los {@code CHECK})
	 */
	public Node(UUID roadmapId, NodeType type, UUID challengeId, Content content, Instant now) {
		this.roadmapId = Objects.requireNonNull(roadmapId);
		this.type = Objects.requireNonNull(type);
		if ((type == NodeType.CHALLENGE) != (challengeId != null)) {
			throw new IllegalArgumentException("Un nodo de desafío lleva su desafío y uno de contenido no lleva ninguno");
		}
		this.challengeId = challengeId;
		this.createdAt = Objects.requireNonNull(now);
		replace(content, now);
	}

	/** Reemplaza lo que se puede cambiar: lo que no viene queda sin valor. */
	public void replace(Content content, Instant now) {
		LivesPolicy policy = Objects.requireNonNull(content.livesPolicy());
		if (policy == LivesPolicy.RECOVERY && type != NodeType.CHALLENGE) {
			throw new IllegalArgumentException("La recuperación es solo de un nodo de desafío");
		}
		this.sectionId = Objects.requireNonNull(content.sectionId());
		this.title = Objects.requireNonNull(content.title());
		this.description = content.description();
		this.resourceUrl = content.resourceUrl();
		this.livesPolicy = policy;
		this.position = content.position();
		this.availableFrom = content.availableFrom();
		this.rule = RuleParser.write(content.rule());
		this.updatedAt = Objects.requireNonNull(now);
	}

	public UUID id() {
		return id;
	}

	public UUID roadmapId() {
		return roadmapId;
	}

	public UUID sectionId() {
		return sectionId;
	}

	public NodeType type() {
		return type;
	}

	public String title() {
		return title;
	}

	public String description() {
		return description;
	}

	public String resourceUrl() {
		return resourceUrl;
	}

	public UUID challengeId() {
		return challengeId;
	}

	public LivesPolicy livesPolicy() {
		return livesPolicy;
	}

	/** Si es un nodo de desafío de recuperación. */
	public boolean isRecovery() {
		return livesPolicy == LivesPolicy.RECOVERY;
	}

	public int position() {
		return position;
	}

	public Instant availableFrom() {
		return availableFrom;
	}

	/** La regla leída otra vez por {@code RuleParser}, o {@code null}. */
	public Rule.Group rule() {
		return RuleParser.read(rule);
	}

	public Instant createdAt() {
		return createdAt;
	}

	public Instant updatedAt() {
		return updatedAt;
	}
}
