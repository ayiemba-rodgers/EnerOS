package io.eneros.edge.access;

import java.util.Optional;

import io.openems.common.exceptions.OpenemsError;
import io.openems.common.exceptions.OpenemsError.OpenemsNamedException;
import io.openems.common.session.Language;
import io.openems.edge.common.user.User;
import io.openems.edge.common.user.UserService;

/** The local users, with a limit on wrong passwords. */
final class LimitedUserService implements UserService {

	/** The local UI sends no user name. */
	private static final String PASSWORD_ONLY = "without a user name";

	private final UserService original;
	private final PasswordLimit limit;

	LimitedUserService(UserService original, PasswordLimit limit) {
		this.original = original;
		this.limit = limit;
	}

	@Override
	public Optional<User> authenticate(String password) {
		return this.limit.attempt(PASSWORD_ONLY, password, () -> this.original.authenticate(password));
	}

	@Override
	public Optional<User> authenticate(String username, String password) {
		// OpenEMS ignores an unknown name and tries the password for every user
		return this.original.getUserById(username).isPresent()
				? this.limit.attempt(username, password, () -> this.original.authenticate(username, password))
				: this.authenticate(password);
	}

	/** EnerOS has no setup keys. Nobody may create an administrator this way. */
	@Override
	public void registerAdminUser(String setupKey, String username, String password, Language language)
			throws OpenemsNamedException {
		throw OpenemsError.COMMON_AUTHENTICATION_FAILED.exception();
	}

	@Override
	public void updateLanguage(Language language) {
		this.original.updateLanguage(language);
	}

	@Override
	public Optional<User> getUserById(String userId) {
		return this.original.getUserById(userId);
	}
}
