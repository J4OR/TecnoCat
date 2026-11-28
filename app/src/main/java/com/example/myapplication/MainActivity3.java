package com.example.myapplication;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;

public class MainActivity3 extends AppCompatActivity {
    private static final int MIN_PASSWORD_LENGTH = 8;
    private EditText etNombreCompleto, etCorreo, etContrasena, etConfirmarContrasena;
    private FirebaseAuth auth;
    private DatabaseReference database;
    private RegistrationConnectionMonitor connectionMonitor;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        setContentView(R.layout.create_account);
        connectionMonitor = new RegistrationConnectionMonitor(this);

        // Conectar los elementos del XML con Java
        etNombreCompleto = findViewById(R.id.etNombreCompleto);
        etCorreo = findViewById(R.id.etCorreo);
        etContrasena = findViewById(R.id.etContrasena);
        etConfirmarContrasena = findViewById(R.id.etConfirmarContrasena);
        PasswordVisibilityToggle.bind(etContrasena, findViewById(R.id.btn_toggle_register_password));
        PasswordVisibilityToggle.bind(etConfirmarContrasena,
                findViewById(R.id.btn_toggle_confirm_password));
        TextView requisitoContrasena = findViewById(R.id.register_password_requirement);
        requisitoContrasena.setText(getString(R.string.register_password_requirement, MIN_PASSWORD_LENGTH));
        actualizarRequisitoContrasena(requisitoContrasena);
        etContrasena.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) { }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) { }

            @Override
            public void afterTextChanged(Editable s) {
                actualizarRequisitoContrasena(requisitoContrasena);
            }
        });

        // Inicializar Firebase Authentication
        auth = FirebaseAuth.getInstance();
        database = FirebaseDatabase.getInstance().getReference("usuarios");

        // Evento del botón para crear cuenta
        findViewById(R.id.btnGuardar).setOnClickListener(v -> registrarUsuario());
        etConfirmarContrasena.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId != EditorInfo.IME_ACTION_DONE) return false;
            registrarUsuario();
            return true;
        });

        View.OnClickListener volverAlInicio = v -> {
            Intent intent = new Intent(this, MainActivity2.class);
            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(intent);
            finish();
        };
        findViewById(R.id.btn_cancel).setOnClickListener(volverAlInicio);
        findViewById(R.id.btn_register_sign_in).setOnClickListener(volverAlInicio);

        View footer = findViewById(R.id.register_footer);
        View footerSpace = findViewById(R.id.register_footer_space);
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            KeyboardUtils.applyImeInsets(v, insets);
            int visibility = insets.isVisible(WindowInsetsCompat.Type.ime()) ? View.GONE : View.VISIBLE;
            footer.setVisibility(visibility);
            footerSpace.setVisibility(visibility);
            return insets;
        });
    }

    private void actualizarRequisitoContrasena(TextView requisito) {
        boolean longitudValida = etContrasena.getText().toString().trim().length() >= MIN_PASSWORD_LENGTH;
        requisito.setTextColor(getColor(longitudValida ? R.color.register_valid : R.color.product_detail_muted));
        requisito.setCompoundDrawablesRelativeWithIntrinsicBounds(
                longitudValida ? R.drawable.ic_register_check : 0, 0, 0, 0);
    }

    private void registrarUsuario() {
        if (!connectionMonitor.refresh()) return;

        // Obtener los datos escritos
        String nombre = etNombreCompleto != null ? etNombreCompleto.getText().toString().trim() : "";
        String correo = etCorreo != null ? etCorreo.getText().toString().trim() : "";
        String contrasena = etContrasena != null ? etContrasena.getText().toString().trim() : "";
        String confirmarContrasena = etConfirmarContrasena != null ? etConfirmarContrasena.getText().toString().trim() : "";

        // Verificar campos vacíos
        if (nombre.isEmpty() ||
                correo.isEmpty() ||
                contrasena.isEmpty() ||
                confirmarContrasena.isEmpty()) {

            Toast.makeText(
                    this,
                    "Completa todos los campos",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        if (contrasena.length() < MIN_PASSWORD_LENGTH) {
            etContrasena.setError(getString(R.string.register_password_requirement, MIN_PASSWORD_LENGTH));
            etContrasena.requestFocus();
            return;
        }

        // Verificar que las contraseñas coincidan
        if (!contrasena.equals(confirmarContrasena)) {

            Toast.makeText(
                    this,
                    "Las contraseñas no coinciden",
                    Toast.LENGTH_SHORT
            ).show();

            return;
        }

        // Registrar usuario en Firebase
        auth.createUserWithEmailAndPassword(correo, contrasena)
                .addOnCompleteListener(this, task -> {

                    if (task.isSuccessful()) {

                        String uid = auth.getCurrentUser().getUid();

                        database.child(uid).child("nombre").setValue(nombre);
                        database.child(uid).child("correo").setValue(correo);
                        database.child(uid).child("rol").setValue("cliente");

                        Toast.makeText(
                                this,
                                "Cuenta creada correctamente",
                                Toast.LENGTH_SHORT
                        ).show();

                        finish();
                    } else {

                        // Obtener el error de Firebase
                        String mensaje = "Error al crear la cuenta";

                        if (task.getException() != null && task.getException().getLocalizedMessage() != null) {
                            mensaje = task.getException().getLocalizedMessage();
                        }

                        Toast.makeText(
                                this,
                                mensaje,
                                Toast.LENGTH_LONG
                        ).show();
                    }
                });
    }

    @Override
    protected void onStart() {
        super.onStart();
        connectionMonitor.start();
    }

    @Override
    protected void onStop() {
        connectionMonitor.stop();
        super.onStop();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        KeyboardUtils.hideKeyboardWhenTappedOutside(this, event);
        return super.dispatchTouchEvent(event);
    }
}
