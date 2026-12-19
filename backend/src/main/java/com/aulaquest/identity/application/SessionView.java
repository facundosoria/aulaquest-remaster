package com.aulaquest.identity.application;

import java.util.Set;

/** Quién está dentro: su cuenta, su organización y lo que puede hacer. */
public record SessionView(AccountView account, OrganizationView organization, Set<String> permissions) {
}
