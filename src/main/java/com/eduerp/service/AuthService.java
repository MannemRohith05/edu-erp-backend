
package com.eduerp.service;

import com.eduerp.dto.AuthResponse;
import com.eduerp.dto.LoginOtpResponse;
import com.eduerp.dto.LoginRequest;
import com.eduerp.dto.RegisterRequest;
import com.eduerp.dto.VerifyOtpRequest;
import com.eduerp.entity.Role;
import com.eduerp.entity.Student;
import com.eduerp.entity.Teacher;
import com.eduerp.entity.User;
import com.eduerp.repository.StudentRepository;
import com.eduerp.repository.TeacherRepository;
import com.eduerp.repository.UserRepository;
import com.eduerp.security.JwtTokenProvider;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.mail.MailException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
@SuppressWarnings("null")
public class AuthService {

    private final UserRepository userRepository;
    private final StudentRepository studentRepository;
    private final TeacherRepository teacherRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final AuthenticationManager authenticationManager;
    private final UserDetailsService userDetailsService;
    private final EmailService emailService;
    private final OtpService otpService;

    private final Map<String, PendingRegistration> pendingRegistrations =
            new ConcurrentHashMap<>();

    // ==========================================
    // USER REGISTRATION
    // ==========================================

    public LoginOtpResponse register(RegisterRequest request) {

        Role requestedRole = publicRegistrationRole(request.getRole());

        String email = request.getEmail().trim().toLowerCase();

        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException("Email already registered");
        }

        if (requestedRole == Role.TEACHER
                && (!StringUtils.hasText(request.getEmployeeId())
                || !StringUtils.hasText(request.getDepartment()))) {

            throw new IllegalArgumentException(
                    "Employee ID and department are required for teacher registration"
            );
        }

        pendingRegistrations.put(
                email,
                new PendingRegistration(request)
        );

        String otp = otpService.createOtp(email);

        String name = fullName(
                request.getFirstName(),
                request.getLastName()
        );

        sendOtp(
                email,
                name,
                otp,
                "EduERP Registration Verification"
        );

        return LoginOtpResponse.builder()
                .message("Verification OTP sent to your email")
                .email(email)
                .expiresInSeconds(otpService.getExpirySeconds())
                .build();
    }

    // ==========================================
    // VERIFY REGISTRATION OTP
    // ==========================================

    @Transactional
    public AuthResponse verifyRegistration(VerifyOtpRequest request) {

        String email = request.getEmail().trim().toLowerCase();

        otpService.verifyOtp(email, request.getOtp());

        PendingRegistration pending =
                pendingRegistrations.remove(email);

        if (pending == null) {
            throw new IllegalArgumentException(
                    "Registration expired. Please register again."
            );
        }

        RegisterRequest registration = pending.request();

        Role requestedRole =
                publicRegistrationRole(registration.getRole());

        if (userRepository.existsByEmail(email)) {
            throw new IllegalArgumentException(
                    "Email already registered"
            );
        }

        User user = User.builder()
                .email(email)
                .password(passwordEncoder.encode(registration.getPassword()))
                .firstName(registration.getFirstName())
                .lastName(registration.getLastName())
                .role(requestedRole)
                .active(true)
                .build();

        User savedUser = userRepository.save(user);

        if (savedUser.getRole() == Role.STUDENT) {

            Student student = Student.builder()
                    .user(savedUser)
                    .studentId(
                            "STU2026" +
                            String.format("%04d", savedUser.getId())
                    )
                    .department("CSE")
                    .semester(2)
                    .enrollmentDate(LocalDate.now())
                    .build();

            studentRepository.save(student);

        } else if (savedUser.getRole() == Role.TEACHER) {

            String employeeId =
                    StringUtils.hasText(registration.getEmployeeId())
                            ? registration.getEmployeeId().trim()
                            : "EMP2026" +
                              String.format("%04d", savedUser.getId());

            if (teacherRepository.existsByEmployeeId(employeeId)) {
                throw new IllegalArgumentException(
                        "Employee ID already registered"
                );
            }

            Teacher teacher = Teacher.builder()
                    .user(savedUser)
                    .employeeId(employeeId)
                    .department(
                            StringUtils.hasText(registration.getDepartment())
                                    ? registration.getDepartment().trim()
                                    : "CSE"
                    )
                    .joiningDate(LocalDate.now())
                    .build();

            teacherRepository.save(teacher);
        }

        UserDetails userDetails =
                userDetailsService.loadUserByUsername(savedUser.getEmail());

        String accessToken =
                jwtTokenProvider.generateToken(userDetails);

        String refreshToken =
                jwtTokenProvider.generateRefreshToken(userDetails);

        return buildAuthResponse(
                savedUser,
                accessToken,
                refreshToken
        );
    }

    // ==========================================
    // LOGIN AND SEND OTP
    // ==========================================

    public LoginOtpResponse login(LoginRequest request) {

        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.getEmail(),
                        request.getPassword()
                )
        );

        User user = userRepository.findByEmail(
                request.getEmail().trim().toLowerCase()
        ).orElseThrow(
                () -> new IllegalArgumentException("User not found")
        );

        String email = user.getEmail().trim().toLowerCase();

        String otp = otpService.createOtp(email);

        String name = fullName(
                user.getFirstName(),
                user.getLastName()
        );

        sendOtp(
                email,
                name,
                otp,
                "EduERP Login Verification"
        );

        return LoginOtpResponse.builder()
                .message("OTP sent to your email")
                .email(email)
                .expiresInSeconds(otpService.getExpirySeconds())
                .build();
    }

    // ==========================================
    // SEND PERSONALIZED HTML OTP EMAIL
    // ==========================================

    private void sendOtp(
            String email,
            String userName,
            String otp,
            String subject) {

        log.info("Attempting OTP email delivery to: {}", email);

        try {

            emailService.sendOtpEmail(
                    email,
                    userName,
                    otp,
                    otpService.getExpirySeconds(),
                    subject
            );

            log.info("OTP email sent successfully to: {}", email);

        } catch (MailException ex) {

            log.error(
                    "OTP email delivery failed for {}. Error: {}",
                    email,
                    ex.getMessage(),
                    ex
            );

            throw new IllegalArgumentException(
                    "Unable to send verification email. Please check Gmail SMTP configuration.",
                    ex
            );
        }
    }

    // ==========================================
    // CREATE FULL USER NAME
    // ==========================================

    private String fullName(
            String firstName,
            String lastName) {

        String first = firstName == null ? "" : firstName.trim();
        String last = lastName == null ? "" : lastName.trim();

        String name = (first + " " + last).trim();

        return name.isEmpty() ? "Student" : name;
    }

    // ==========================================
    // ALLOWED PUBLIC REGISTRATION ROLES
    // ==========================================

    private Role publicRegistrationRole(Role role) {

        Role requestedRole = role == null
                ? Role.STUDENT
                : role;

        if (requestedRole != Role.STUDENT
                && requestedRole != Role.TEACHER) {

            throw new IllegalArgumentException(
                    "Public registration is limited to student or teacher accounts"
            );
        }

        return requestedRole;
    }

    // ==========================================
    // VERIFY LOGIN OTP
    // ==========================================

    public AuthResponse verifyOtp(VerifyOtpRequest request) {

        otpService.verifyOtp(
                request.getEmail(),
                request.getOtp()
        );

        User user = userRepository.findByEmail(
                request.getEmail().trim().toLowerCase()
        ).orElseThrow(
                () -> new IllegalArgumentException("User not found")
        );

        UserDetails userDetails =
                userDetailsService.loadUserByUsername(user.getEmail());

        String accessToken =
                jwtTokenProvider.generateToken(userDetails);

        String refreshToken =
                jwtTokenProvider.generateRefreshToken(userDetails);

        return buildAuthResponse(
                user,
                accessToken,
                refreshToken
        );
    }

    // ==========================================
    // REFRESH TOKEN
    // ==========================================

    public AuthResponse refreshToken(String refreshToken) {

        String userEmail =
                jwtTokenProvider.extractUsername(refreshToken);

        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(
                        () -> new IllegalArgumentException("User not found")
                );

        UserDetails userDetails =
                userDetailsService.loadUserByUsername(userEmail);

        if (!jwtTokenProvider.isTokenValid(
                refreshToken,
                userDetails)) {

            throw new IllegalArgumentException("Invalid refresh token");
        }

        String newAccessToken =
                jwtTokenProvider.generateToken(userDetails);

        return buildAuthResponse(
                user,
                newAccessToken,
                refreshToken
        );
    }

    // ==========================================
    // BUILD AUTHENTICATION RESPONSE
    // ==========================================

    private AuthResponse buildAuthResponse(
            User user,
            String accessToken,
            String refreshToken) {

        return AuthResponse.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .tokenType("Bearer")
                .expiresIn(jwtTokenProvider.getJwtExpiration())
                .user(
                        AuthResponse.UserDTO.builder()
                                .id(user.getId())
                                .email(user.getEmail())
                                .firstName(user.getFirstName())
                                .lastName(user.getLastName())
                                .role(user.getRole())
                                .build()
                )
                .build();
    }

    private record PendingRegistration(RegisterRequest request) {
    }
}
