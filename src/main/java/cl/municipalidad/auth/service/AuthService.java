package cl.municipalidad.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import cl.municipalidad.auth.dto.request.DtoAuthRequest;
import cl.municipalidad.auth.dto.response.DtoAuthResponse;
import cl.municipalidad.auth.dto.response.UsuarioDto;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
public class AuthService {

    private final RestClient restClient;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;

    @Value("${AUTH_USUARIOS_SECRET:}")
    private String usuariosSecret = "";

    public AuthService(@LoadBalanced RestClient.Builder restClientBuilder, JwtService jwtService,
            PasswordEncoder passwordEncoder) {
        this.restClient = restClientBuilder.build();
        this.jwtService = jwtService;
        this.passwordEncoder = passwordEncoder;
    }

    public DtoAuthResponse login(DtoAuthRequest request) {

        log.info("Iniciando proceso de login para usuario {}", request.getEmail());

        UsuarioDto usuario;
        try {
            log.debug("Llamando a MS-Usuarios...");
            usuario = restClient.get()
            .uri("http://ms-usuarios/api/v1/usuarios/internal/buscar/email/{email}", request.getEmail())
            .header("X-Auth-Usuarios-Secret", usuariosSecret)
            .retrieve()
            .body(UsuarioDto.class);

        } catch (HttpClientErrorException.NotFound e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario o password incorrecto");
        } catch (RestClientException | IllegalStateException e) {
            log.error("No se pudo consultar MS-Usuarios: {}", e.getClass().getSimpleName());
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inicio de sesión temporalmente no disponible");
        }

        if (usuario == null) {
            log.error("MS-Usuarios devolvió una respuesta vacía durante el login");
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Inicio de sesión temporalmente no disponible");
        }
        
        if (!usuario.getActivo()) {
            log.error("Login fallido: Usuario {} esta deshabilitado", request.getEmail());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Usuario o password incorrecto");
        }

        if (!passwordEncoder.matches(request.getPassword(), usuario.getPassword())) {
            log.error("Login fallido: Contraseña incorrecta para el usuario {}", request.getEmail());
            throw new ResponseStatusException(
                    HttpStatus.UNAUTHORIZED,
                    "Usuario o password incorrecto");
        }

        log.info("Login exitoso para el usuario: {} ({}) con rol {}",
            usuario.getNombre(),
            usuario.getEmail(),
            usuario.getRolUsuario());
            

        String token = jwtService.generarToken(
            usuario.getNombre(),
            usuario.getRolUsuario().name(),
            usuario.getEmail(),
            usuario.getId());
             
        return new DtoAuthResponse(token);
    }

    
}
