package com.aulaquest.practical.domain;

/** Los permisos de {@code practical} ({@code plan.md}, "Permisos"). Quién tiene cada uno: {@link PracticalAccess}. */
public final class PracticalPermissions {

	public static final String GIT_MANAGE = "practical.git.manage";
	public static final String CONTENT_READ = "practical.content.read";
	public static final String CONTENT_WRITE = "practical.content.write";
	public static final String CONTENT_MANAGE_ALL = "practical.content.manage-all";
	public static final String SUBMISSIONS_READ = "practical.submissions.read";
	public static final String ATTEMPTS_SELF = "practical.attempts.self";

	private PracticalPermissions() {
	}
}
