package com.example.myapplication;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.MotionEvent;
import android.widget.Button;
import android.widget.EditText;
import android.widget.GridLayout;
import android.widget.ImageButton;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.EdgeToEdge;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;
import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import java.util.ArrayList;
import java.math.BigDecimal;
import com.example.myapplication.CatalogFilters.Category;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

public class MainActivity5 extends AppCompatActivity {

    private GridLayout glProductsContainer;
    private EditText etSearch;
    private Button btnFilterAll, btnFilterPhones, btnFilterPcs;
    private DatabaseReference productosRef;

    private final List<DataSnapshot> allProductsList = new ArrayList<>();
    private Category selectedCategory = Category.ALL;
    private String searchQuery = "";
    private final android.os.Handler searchHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable renderSearch = this::filtrarYMostrarProductos;
    private java.math.BigDecimal maxPrice;
    private String ramFilter = "", storageFilter = "";
    private ImageButton advancedFilters;
    private TextView resultCount;
    private TextView sortButton;
    private int sortOrder;
    private static final int[] SORT_LABELS = {R.string.showcase_sort_relevance, R.string.showcase_sort_price_asc,
            R.string.showcase_sort_price_desc, R.string.showcase_sort_name};
    private boolean productsLoaded = false;
    private final Set<String> favoriteProductIds = new HashSet<>();
    private boolean favoritesLoaded = false;
    private boolean favoritesOnly = false;
    private boolean restoreCatalogAfterLeavingFavorites = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ThemeUtils.applySavedTheme(this);

        EdgeToEdge.enable(this);
        setContentView(R.layout.catalog_phone);

        glProductsContainer = findViewById(R.id.gl_products_container);
        etSearch = findViewById(R.id.et_search);
        btnFilterAll = findViewById(R.id.btn_filter_all);
        btnFilterPhones = findViewById(R.id.btn_filter_phones);
        btnFilterPcs = findViewById(R.id.btn_filter_pcs);
        advancedFilters = findViewById(R.id.btn_catalog_advanced_filters);
        resultCount = findViewById(R.id.tv_showcase_count);
        sortButton = findViewById(R.id.tv_showcase_sort);
        sortButton.setOnClickListener(v -> showSortOptions());
        findViewById(R.id.btn_showcase_help).setOnClickListener(v -> openStoreHelp());
        advancedFilters.setOnClickListener(v -> showAdvancedFilters());
        advancedFilters.setEnabled(false);
        String initialCategory = getIntent().getStringExtra("FILTER_CATEGORY");
        selectedCategory = Category.fromName(initialCategory);
        favoritesOnly = "Favoritos".equalsIgnoreCase(initialCategory);
        if (savedInstanceState != null) {
            sortOrder = savedInstanceState.getInt("catalog_sort");
            selectedCategory = Category.valueOf(savedInstanceState.getString(
                    "catalog_category", selectedCategory.name()));
            favoritesOnly = savedInstanceState.getBoolean("catalog_favorites", favoritesOnly);
            maxPrice = CatalogFilters.price(savedInstanceState.getString("catalog_budget"));
            if (selectedCategory != Category.ALL) {
                ramFilter = savedInstanceState.getString("catalog_ram", "");
                storageFilter = savedInstanceState.getString("catalog_storage", "");
            }
        }
        sortButton.setText(SORT_LABELS[sortOrder]);
        updateAdvancedFilterLabel();

        productosRef = FirebaseDatabase.getInstance().getReference("productos");

        actualizarEstiloBotonesFiltro();
        View filterBar = findViewById(R.id.ll_filters);
        if (!favoritesOnly && filterBar != null) {
            filterBar.setAlpha(0f);
            filterBar.setTranslationY(-8f);
            filterBar.post(() -> filterBar.animate().alpha(1f).translationY(0f).setDuration(180).start());
        }
        if (favoritesOnly) {
            if (filterBar != null) filterBar.setVisibility(View.GONE);
            findViewById(R.id.tv_catalog_subtitle).setVisibility(View.GONE);
            TextView title = findViewById(R.id.tv_header_title);
            if (title != null) title.setText(R.string.menu_favs);
        }
        cargarFavoritosDelUsuario();

        if (btnFilterAll != null) {
            btnFilterAll.setOnClickListener(v -> selectCategory(Category.ALL));
        }

        if (btnFilterPhones != null) {
            btnFilterPhones.setOnClickListener(v -> selectCategory(Category.PHONES));
        }

        if (btnFilterPcs != null) {
            btnFilterPcs.setOnClickListener(v -> selectCategory(Category.COMPUTERS));
        }

        if (etSearch != null) {
            etSearch.addTextChangedListener(new TextWatcher() {
                @Override
                public void beforeTextChanged(CharSequence s, int start, int count, int after) {
                }

                @Override
                public void onTextChanged(CharSequence s, int start, int before, int count) {
                    searchQuery = CatalogFilters.normalize(s.toString());
                    searchHandler.removeCallbacks(renderSearch);
                    searchHandler.postDelayed(renderSearch, 180);
                }

                @Override
                public void afterTextChanged(Editable s) {
                }
            });
        }

        cargarProductosDesdeFirebase();
        if (savedInstanceState == null && getIntent().getBooleanExtra("FOCUS_CATALOG_SEARCH", false)) {
            etSearch.requestFocus();
            etSearch.post(() -> getSystemService(android.view.inputmethod.InputMethodManager.class)
                    .showSoftInput(etSearch, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT));
        }

        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.CATALOG);

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main), (v, insets) -> {
            KeyboardUtils.applyImeInsets(v, insets);
            return insets;
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (restoreCatalogAfterLeavingFavorites) {
            restoreCatalogAfterLeavingFavorites = false;
            mostrarCatalogoCompleto();
        }
        BottomNavBarHelper.setup(this, BottomNavBarHelper.Tab.CATALOG);
    }

    @Override
    protected void onPause() {
        if (favoritesOnly) {
            restoreCatalogAfterLeavingFavorites = true;
        }
        super.onPause();
    }

    private void mostrarCatalogoCompleto() {
        favoritesOnly = false;
        View filterBar = findViewById(R.id.ll_filters);
        if (filterBar != null) filterBar.setVisibility(View.VISIBLE);
        findViewById(R.id.tv_catalog_subtitle).setVisibility(View.VISIBLE);

        TextView title = findViewById(R.id.tv_header_title);
        if (title != null) title.setText(R.string.catalog_title);

        selectCategory(Category.ALL);
    }

    private void selectCategory(Category category) {
        if (selectedCategory != category) {
            applyFilters(category, maxPrice, "", "");
            return;
        }
        actualizarEstiloBotonesFiltro();
        filtrarYMostrarProductos();
    }

    private void actualizarEstiloBotonesFiltro() {
        int activeBg = R.drawable.bg_add_button;
        int inactiveBg = R.drawable.bg_showcase_search;
        int activeColor = ContextCompat.getColor(this, R.color.on_primary);
        int inactiveColor = ContextCompat.getColor(this, R.color.product_detail_muted);

        if (btnFilterAll != null) {
            boolean active = selectedCategory == Category.ALL;
            btnFilterAll.setBackgroundResource(active ? activeBg : inactiveBg);
            btnFilterAll.setTextColor(active ? activeColor : inactiveColor);
            aplicarColorSombra(btnFilterAll, active);
        }

        if (btnFilterPhones != null) {
            boolean active = selectedCategory == Category.PHONES;
            btnFilterPhones.setBackgroundResource(active ? activeBg : inactiveBg);
            btnFilterPhones.setTextColor(active ? activeColor : inactiveColor);
            aplicarColorSombra(btnFilterPhones, active);
        }

        if (btnFilterPcs != null) {
            boolean active = selectedCategory == Category.COMPUTERS;
            btnFilterPcs.setBackgroundResource(active ? activeBg : inactiveBg);
            btnFilterPcs.setTextColor(active ? activeColor : inactiveColor);
            aplicarColorSombra(btnFilterPcs, active);
        }
    }

    private void aplicarColorSombra(Button button, boolean activo) {
        int shadowColor = ContextCompat.getColor(this,
                activo ? R.color.brand_blue : R.color.text_grey);
        button.setOutlineSpotShadowColor(shadowColor);
        button.setOutlineAmbientShadowColor(shadowColor);
    }

    private void cargarProductosDesdeFirebase() {
        mostrarEstado(getString(R.string.loading_products), true);
        productosRef.addValueEventListener(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                allProductsList.clear();
                if (snapshot.exists()) {
                    for (DataSnapshot productSnap : snapshot.getChildren()) {
                        allProductsList.add(productSnap);
                    }
                }
                productsLoaded = true;
                advancedFilters.setEnabled(true);
                filtrarYMostrarProductos();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                productsLoaded = true;
                mostrarEstado(getString(R.string.error_loading_products), false);
            }
        });
    }

    private void cargarFavoritosDelUsuario() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            favoritesLoaded = true;
            if (favoritesOnly) mostrarEstado(getString(R.string.favorite_login_required), false);
            return;
        }
        mostrarEstado(getString(R.string.loading_products), true);
        FirebaseDatabase.getInstance().getReference("favoritos").child(user.getUid())
                .addValueEventListener(new ValueEventListener() {
                    @Override
                    public void onDataChange(@NonNull DataSnapshot snapshot) {
                        favoriteProductIds.clear();
                        for (DataSnapshot favorite : snapshot.getChildren()) {
                            if (Boolean.TRUE.equals(favorite.getValue(Boolean.class))) {
                                favoriteProductIds.add(favorite.getKey());
                            }
                        }
                        favoritesLoaded = true;
                        filtrarYMostrarProductos();
                    }

                    @Override
                    public void onCancelled(@NonNull DatabaseError error) {
                        favoritesLoaded = true;
                        mostrarEstado(getString(R.string.favorite_load_error), false);
                    }
                });
    }

    private void filtrarYMostrarProductos() {
        if (glProductsContainer == null) return;
        if (favoritesOnly && FirebaseAuth.getInstance().getCurrentUser() == null) {
            if (productsLoaded) mostrarEstado(getString(R.string.favorite_login_required), false);
            return;
        }
        glProductsContainer.removeAllViews();

        for (DataSnapshot productSnap : sortedProducts()) {
            String prodId = ProductShowcaseCard.id(productSnap);
            Boolean activo = productSnap.child("activo").getValue(Boolean.class);
            if (Boolean.FALSE.equals(activo)) continue;
            if (favoritesOnly && !favoriteProductIds.contains(prodId)) continue;
            String nombre = productSnap.child("nombre").getValue(String.class);
            String categoria = productSnap.child("categoria").getValue(String.class);
            Object precioObj = productSnap.child("precio").getValue();

            if (nombre == null) nombre = "";
            if (categoria == null) categoria = "";

            if (!selectedCategory.matches(categoria)) continue;

            String ram = CatalogFilters.capacity(productSnap, "ram");
            String storage = CatalogFilters.capacity(productSnap, "almacenamiento");
            boolean pasaBusqueda = CatalogFilters.matchesSearch(searchQuery,
                    nombre + " " + categoria + " " + ram + " " + storage);
            if (!ramFilter.isEmpty() && !ramFilter.equals(ram)) continue;
            if (!storageFilter.isEmpty() && !storageFilter.equals(storage)) continue;
            if (maxPrice != null) {
                java.math.BigDecimal price = CatalogFilters.price(precioObj);
                if (price == null || price.signum() < 0 || price.compareTo(maxPrice) > 0) continue;
            }

            if (pasaBusqueda) {
                View itemView = getLayoutInflater().inflate(R.layout.item_catalog_product, glProductsContainer, false);
                ProductShowcaseCard.bind(this, itemView, productSnap, favoriteProductIds);
                glProductsContainer.addView(itemView);
            }
        }
        showResultCount(glProductsContainer.getChildCount());
        if (productsLoaded && (!favoritesOnly || favoritesLoaded) && glProductsContainer.getChildCount() == 0) {
            int message = activeFilterCount() > 0 || !searchQuery.isEmpty()
                    ? R.string.catalog_filters_empty
                    : favoritesOnly ? R.string.favorite_empty : R.string.empty_products_catalog;
            mostrarEstado(getString(message), false);
        }
    }

    private List<DataSnapshot> sortedProducts() {
        if (sortOrder == 0) return allProductsList;
        List<DataSnapshot> sorted = new ArrayList<>(allProductsList);
        sorted.sort((first, second) -> {
            if (sortOrder == 3) {
                return CatalogFilters.normalize(first.child("nombre").getValue(String.class))
                        .compareTo(CatalogFilters.normalize(second.child("nombre").getValue(String.class)));
            }
            BigDecimal a = CatalogFilters.price(first.child("precio").getValue());
            BigDecimal b = CatalogFilters.price(second.child("precio").getValue());
            if (a == null) return b == null ? 0 : 1;
            if (b == null) return -1;
            return sortOrder == 1 ? a.compareTo(b) : b.compareTo(a);
        });
        return sorted;
    }

    private void showResultCount(int count) {
        resultCount.setText(productsLoaded && (!favoritesOnly || favoritesLoaded)
                ? getResources().getQuantityString(R.plurals.showcase_product_count, count, count) : "");
    }

    private void showSortOptions() {
        String[] labels = new String[SORT_LABELS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = getString(SORT_LABELS[i]);
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(R.string.showcase_sort_title)
                .setSingleChoiceItems(labels, sortOrder, (dialog, selection) -> {
                    sortOrder = selection;
                    sortButton.setText(SORT_LABELS[selection]);
                    filtrarYMostrarProductos();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void openStoreHelp() {
        StoreContact.openWhatsApp(this, getString(R.string.showcase_help_message));
    }

    private int activeFilterCount() {
        return (selectedCategory == Category.ALL ? 0 : 1) + (maxPrice == null ? 0 : 1)
                + (ramFilter.isEmpty() ? 0 : 1) + (storageFilter.isEmpty() ? 0 : 1);
    }

    private void updateAdvancedFilterLabel() {
        int count = activeFilterCount();
        advancedFilters.setContentDescription(count == 0 ? getString(R.string.catalog_filters)
                : getString(R.string.catalog_filters_count, count));
        advancedFilters.setBackgroundResource(count == 0
                ? R.drawable.bg_product_detail_round : R.drawable.bg_showcase_round);
        int color = ContextCompat.getColor(this, count == 0 ? R.color.product_detail_ink : android.R.color.white);
        advancedFilters.setImageTintList(android.content.res.ColorStateList.valueOf(color));
    }

    private void showAdvancedFilters() {
        List<DataSnapshot> products = new ArrayList<>();
        for (DataSnapshot product : allProductsList) {
            if (Boolean.FALSE.equals(product.child("activo").getValue(Boolean.class))) continue;
            if (favoritesOnly && !favoriteProductIds.contains(ProductShowcaseCard.id(product))) continue;
            products.add(product);
        }
        new CatalogFilterSheet(this, products, selectedCategory, maxPrice, ramFilter, storageFilter,
                this::applyFilters).show();
    }


    private void applyFilters(Category category, java.math.BigDecimal price, String ram, String storage) {
        selectedCategory = category;
        maxPrice = price;
        ramFilter = category == Category.ALL ? "" : ram;
        storageFilter = category == Category.ALL ? "" : storage;
        actualizarEstiloBotonesFiltro();
        updateAdvancedFilterLabel();
        filtrarYMostrarProductos();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        super.onSaveInstanceState(state);
        state.putInt("catalog_sort", sortOrder);
        state.putString("catalog_category", selectedCategory.name());
        state.putBoolean("catalog_favorites", favoritesOnly);
        if (maxPrice != null) state.putString("catalog_budget", maxPrice.toPlainString());
        state.putString("catalog_ram", ramFilter);
        state.putString("catalog_storage", storageFilter);
    }

    @Override
    protected void onDestroy() {
        searchHandler.removeCallbacks(renderSearch);
        super.onDestroy();
    }

    private void mostrarEstado(String mensaje, boolean cargando) {
        if (glProductsContainer == null) return;
        glProductsContainer.removeAllViews();
        View estado;
        if (cargando) {
            ProgressBar progress = new ProgressBar(this);
            progress.setIndeterminate(true);
            progress.setContentDescription(getString(R.string.loading_products));
            estado = progress;
        } else {
            TextView text = new TextView(this);
            text.setText(mensaje);
            text.setTextSize(16);
            text.setGravity(android.view.Gravity.CENTER);
            text.setPadding(16, 24, 16, 24);
            text.setFocusable(true);
            estado = text;
        }
        GridLayout.LayoutParams params = new GridLayout.LayoutParams();
        params.width = GridLayout.LayoutParams.MATCH_PARENT;
        params.height = GridLayout.LayoutParams.WRAP_CONTENT;
        params.columnSpec = GridLayout.spec(0, 2, 1f);
        estado.setLayoutParams(params);
        glProductsContainer.addView(estado);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        KeyboardUtils.hideKeyboardWhenTappedOutside(this, event);
        return super.dispatchTouchEvent(event);
    }
}
