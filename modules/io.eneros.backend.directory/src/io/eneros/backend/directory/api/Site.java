package io.eneros.backend.directory.api;

/**
 * A registered site with its Edge. The MVP has one Edge per site.
 *
 * @param siteId the Site-ID
 * @param edgeId the Edge-ID
 * @param name   the name shown to users
 */
public record Site(String siteId, String edgeId, String name) {
}
