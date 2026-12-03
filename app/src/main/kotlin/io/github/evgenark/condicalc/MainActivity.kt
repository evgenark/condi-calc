package io.github.evgenark.condicalc

import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import io.github.evgenark.condicalc.data.BackupJson
import io.github.evgenark.condicalc.data.Repo
import io.github.evgenark.condicalc.ui.products.ProductsFragment
import io.github.evgenark.condicalc.ui.recipes.RecipesFragment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private val exportFileLauncher =
        registerForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")
        ) { uri: Uri? ->
            if (uri != null) {
                lifecycleScope.launch {
                    try {
                        val json = withContext(Dispatchers.IO) {
                            val backupData = Repo.createBackupData()
                            BackupJson.encode(backupData)
                        }

                        withContext(Dispatchers.IO) {
                            contentResolver.openOutputStream(uri, "wt")?.use { output ->
                                output.write(json.toByteArray(Charsets.UTF_8))
                            } ?: throw IllegalStateException(
                                "Не удалось открыть файл для записи"
                            )
                        }

                        Toast.makeText(
                            this@MainActivity,
                            "Резервная копия успешно сохранена",
                            Toast.LENGTH_LONG
                        ).show()

                    } catch (e: Exception) {
                        Toast.makeText(
                            this@MainActivity,
                            "Ошибка экспорта: ${e.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

    private val importFileLauncher =
        registerForActivityResult(
            ActivityResultContracts.OpenDocument()
        ) { uri: Uri? ->
            if (uri != null) {
                lifecycleScope.launch {
                    try {
                        // Читаем выбранный файл.
                        val json = withContext(Dispatchers.IO) {
                            contentResolver.openInputStream(uri)?.use { input ->
                                input.bufferedReader(Charsets.UTF_8).readText()
                            } ?: throw IllegalStateException(
                                "Не удалось открыть файл"
                            )
                        }

                        // Проверяем содержимое резервной копии.
                        val backupData = withContext(Dispatchers.IO) {
                            BackupJson.decode(json)
                        }

                        // Просим пользователя подтвердить импорт.
                        MaterialAlertDialogBuilder(this@MainActivity)
                            .setTitle("Импорт резервной копии")
                            .setMessage(
                                "Файл успешно проверен.\n\n" +
                                    "Продуктов: ${backupData.products.size}\n" +
                                    "Архивов: ${backupData.archive.size}\n\n" +
                                    "Перед импортом будет создана резервная " +
                                    "копия текущих данных.\n\n" +
                                    "Продолжить?"
                            )
                            .setNegativeButton("Отмена", null)
                            .setPositiveButton("Импортировать") { _, _ ->
                                lifecycleScope.launch {
                                    try {
                                        val result = withContext(Dispatchers.IO) {
                                            Repo.importBackupData(backupData)
                                        }

                                        MaterialAlertDialogBuilder(this@MainActivity)
                                            .setTitle("Импорт завершён")
                                            .setMessage(
                                                "Продукты обновлены: " +
                                                    "${result.updatedProducts}\n" +
                                                    "Продукты добавлены: " +
                                                    "${result.addedProducts}\n" +
                                                    "Архивы добавлены: " +
                                                    "${result.addedArchives}\n" +
                                                    "Дубликаты архивов пропущены: " +
                                                    "${result.skippedArchives}\n\n" +
                                                    "Резервная копия перед импортом " +
                                                    "сохранена:\n" +
                                                    result.backupFileName
                                            )
                                            .setPositiveButton("ОК", null)
                                            .show()

                                    } catch (e: Exception) {
                                        MaterialAlertDialogBuilder(this@MainActivity)
                                            .setTitle("Ошибка импорта")
                                            .setMessage(
                                                e.message ?: "Неизвестная ошибка"
                                            )
                                            .setPositiveButton("ОК", null)
                                            .show()
                                    }
                                }
                            }
                            .show()

                    } catch (e: Exception) {
                        Toast.makeText(
                            this@MainActivity,
                            "Ошибка чтения файла: ${e.message}",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        setSupportActionBar(findViewById(R.id.toolbar))

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.root)) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(
                bars.left,
                bars.top,
                bars.right,
                bars.bottom
            )
            insets
        }

        if (savedInstanceState == null) {
            replace(RecipesFragment())
        }

        findViewById<BottomNavigationView>(R.id.bottomNav).setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_recipes -> replace(RecipesFragment())
                R.id.nav_products -> replace(ProductsFragment())
            }
            true
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.main_menu, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.action_export -> {
                exportFileLauncher.launch("condicalc-backup.json")
                return true
            }

            R.id.action_import -> {
                importFileLauncher.launch(arrayOf("application/json"))
                return true
            }
        }

        return super.onOptionsItemSelected(item)
    }

    private fun replace(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.container, fragment)
            .commit()
    }
}
