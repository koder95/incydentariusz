package pl.koder95.incydentariusz.web.security;

import java.util.Locale;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import pl.koder95.incydentariusz.user.AppUserRepository;

/**
 * Logowanie adresem e-mail na konta z bazy. Konto bez hasła nie może się zalogować.
 *
 * <p>Niepotwierdzony adres jest zgłaszany jako „wygasłe dane logowania”: Spring Security sprawdza
 * to dopiero po poprawnym haśle, więc komunikat o braku potwierdzenia nie zdradza obcym, że konto
 * istnieje.
 */
@Service
class AppUserDetailsService implements UserDetailsService {

  private final AppUserRepository users;

  AppUserDetailsService(AppUserRepository users) {
    this.users = users;
  }

  @Override
  public UserDetails loadUserByUsername(String username) {
    return users
        .findByEmail(username.strip().toLowerCase(Locale.ROOT))
        .filter(user -> user.getPasswordHash() != null)
        .map(user ->
            User.withUsername(user.getEmail())
                .password(user.getPasswordHash())
                .roles(user.getRole().name())
                .disabled(!user.isEnabled())
                .credentialsExpired(!user.isEmailVerified())
                .build())
        .orElseThrow(() -> new UsernameNotFoundException("Nie ma konta z hasłem dla tego adresu."));
  }
}
