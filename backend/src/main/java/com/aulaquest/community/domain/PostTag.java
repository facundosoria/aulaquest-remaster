package com.aulaquest.community.domain;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import org.hibernate.annotations.TenantId;

/** Qué etiquetas lleva una publicación. */
@Entity(name = "CommunityPostTag")
@Table(name = "community_post_tag")
@IdClass(PostTag.Key.class)
public class PostTag {

	@Id
	@Column(name = "post_id", nullable = false, updatable = false)
	private UUID postId;

	@Id
	@Column(name = "tag_id", nullable = false, updatable = false)
	private UUID tagId;

	@TenantId
	@Column(name = "organization_id", nullable = false, updatable = false)
	private UUID organizationId;

	protected PostTag() {
	}

	public PostTag(UUID postId, UUID tagId) {
		this.postId = Objects.requireNonNull(postId);
		this.tagId = Objects.requireNonNull(tagId);
	}

	public UUID postId() {
		return postId;
	}

	public UUID tagId() {
		return tagId;
	}

	/** La clave compuesta. */
	public static class Key implements Serializable {

		private UUID postId;
		private UUID tagId;

		public Key() {
		}

		public Key(UUID postId, UUID tagId) {
			this.postId = postId;
			this.tagId = tagId;
		}

		@Override
		public boolean equals(Object other) {
			return other instanceof Key key && Objects.equals(postId, key.postId) && Objects.equals(tagId, key.tagId);
		}

		@Override
		public int hashCode() {
			return Objects.hash(postId, tagId);
		}
	}
}
