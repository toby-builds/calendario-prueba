"""Cuarto arreglo: icono aparte del nombre, y los dos fallos de personalizacion.

1) Columna nueva `icono` en la tabla de calendarios (version 14 de la base) y campo
   aparte en el dialogo de editar, como en Proton.
2) Renombrar ya no se rechaza cuando hay dos o mas suscripciones: se compara por
   nombre en vez de por tipo.
3) La pantalla Suscripciones muestra el nombre, el color y el icono del calendario,
   no los viejos guardados aparte.
"""
import io
import re
import sys

fallos = []


def cambia(ruta, viejo, nuevo, veces=1):
    with io.open(ruta, encoding="utf-8") as f:
        t = f.read()
    if t.count(viejo) != veces:
        fallos.append("%s: esperaba %d, hay %d" % (ruta, veces, t.count(viejo)))
        return
    with io.open(ruta, "w", encoding="utf-8") as f:
        f.write(t.replace(viejo, nuevo))
    print("ok", ruta)


K = "app/src/main/kotlin/org/fossify/calendar/"

# 1) entidad
cambia(K + "models/CalendarEntity.kt",
       """    @ColumnInfo(name = "type") var type: Int = OTHER_EVENT
) {
    fun getDisplayTitle() =
        if (caldavCalendarId == 0) title else "$caldavDisplayName ($caldavEmail)"
""",
       """    @ColumnInfo(name = "type") var type: Int = OTHER_EVENT,
    @ColumnInfo(name = "icono") var icono: String = ""
) {
    fun getDisplayTitle() =
        if (caldavCalendarId == 0) title else "$caldavDisplayName ($caldavEmail)"

    /** Nombre con el icono delante, para las listas. El icono va aparte del nombre. */
    fun getDisplayTitleConIcono(): String {
        val base = getDisplayTitle()
        return if (icono.isBlank()) base else "$icono $base"
    }
""")

# 2) base de datos
cambia(K + "databases/EventsDatabase.kt", "version = 13", "version = 14")
cambia(K + "databases/EventsDatabase.kt",
       """        private val MIGRATION_1_2 = object : Migration(1, 2) {""",
       """        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(database: SupportSQLiteDatabase) {
                database.apply {
                    // Icono del calendario, aparte del nombre. Vacio = sin icono.
                    execSQL("ALTER TABLE event_types ADD COLUMN icono TEXT NOT NULL DEFAULT ''")
                }
            }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {""")
cambia(K + "databases/EventsDatabase.kt",
       """                            .addMigrations(MIGRATION_12_13)""",
       """                            .addMigrations(MIGRATION_12_13)
                            .addMigrations(MIGRATION_13_14)""")

# 3) campo en el dialogo
cambia("app/src/main/res/layout/dialog_calendar.xml",
       """    <org.fossify.commons.views.MyTextView
        android:id="@+id/type_color_label\"""",
       """    <org.fossify.commons.views.MyTextInputLayout
        android:id="@+id/type_icono_hint"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_marginBottom="@dimen/activity_margin"
        android:hint="@string/icono_calendario">

        <com.google.android.material.textfield.TextInputEditText
            android:id="@+id/type_icono"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:inputType="textNoSuggestions"
            android:maxLength="4"
            android:singleLine="true"
            android:textCursorDrawable="@null"
            android:textSize="@dimen/bigger_text_size" />

    </org.fossify.commons.views.MyTextInputLayout>

    <org.fossify.commons.views.MyTextView
        android:id="@+id/type_color_label\"""")

# 4) dialogo: leer y guardar el icono, y arreglar el nombre repetido
cambia(K + "dialogs/EditCalendarDialog.kt",
       """            typeTitle.setText(calendar!!.title)""",
       """            typeTitle.setText(calendar!!.title)
            typeIcono.setText(calendar!!.icono)""")
cambia(K + "dialogs/EditCalendarDialog.kt",
       """                            calendarConfirmed(binding.typeTitle.value, alertDialog)""",
       """                            calendarConfirmed(binding.typeTitle.value, binding.typeIcono.value, alertDialog)""")
cambia(K + "dialogs/EditCalendarDialog.kt",
       """    private fun calendarConfirmed(title: String, dialog: AlertDialog) {
        val calendarClass = calendar?.type ?: OTHER_EVENT
        val calendarId = if (calendarClass == OTHER_EVENT) {
            activity.eventsHelper.getCalendarIdWithTitle(title)
        } else {
            activity.eventsHelper.getCalendarIdWithClass(calendarClass)
        }""",
       """    private fun calendarConfirmed(title: String, icono: String, dialog: AlertDialog) {
        val calendarClass = calendar?.type ?: OTHER_EVENT
        // Los calendarios propios y los de fuera comparten tipo, asi que buscar "otro del
        // mismo tipo" daba el nombre por ocupado y no dejaba renombrar con dos o mas
        // suscripciones. Para esos se compara por nombre; CalDAV se queda como estaba.
        val calendarId = if (calendarClass == OTHER_EVENT) {
            activity.eventsHelper.getIdDeCalendarioLocalPorNombre(title)
        } else {
            activity.eventsHelper.getCalendarIdWithClass(calendarClass)
        }""")
cambia(K + "dialogs/EditCalendarDialog.kt",
       """        calendar!!.title = title
        if (calendar!!.caldavCalendarId != 0) {""",
       """        calendar!!.title = title
        calendar!!.icono = icono.trim().take(4)
        if (calendar!!.caldavCalendarId != 0) {""")

# 5) helper para buscar por nombre entre los calendarios propios
cambia(K + "helpers/EventsHelper.kt",
       """    private fun getLocalCalendarIdWithTitle(title: String) =""",
       """    fun getIdDeCalendarioLocalPorNombre(title: String) =
        calendarsDB.getLocalCalendarIdWithTitle(title) ?: -1L

    private fun getLocalCalendarIdWithTitle(title: String) =""")

# 6) donde se muestran los nombres
cambia(K + "adapters/ManageCalendarsAdapter.kt",
       """            calendarTitle.text = calendar.getDisplayTitle()""",
       """            calendarTitle.text = calendar.getDisplayTitleConIcono()""")
cambia(K + "adapters/FilterCalendarAdapter.kt",
       """                filterCalendarCheckbox.text = calendar.getDisplayTitle()""",
       """                filterCalendarCheckbox.text = calendar.getDisplayTitleConIcono()""")
cambia(K + "dialogs/SelectCalendarDialog.kt",
       """            text = calendar.getDisplayTitle()""",
       """            text = calendar.getDisplayTitleConIcono()""")
cambia(K + "fragments/DayFragment.kt",
       """nombres[id] = it.getDisplayTitle() }""",
       """nombres[id] = it.getDisplayTitleConIcono() }""")

# 7) Suscripciones: nombre, color e icono del calendario
cambia(K + "activities/SuscripcionesActivity.kt",
       """import org.fossify.calendar.helpers.Suscripcion""",
       """import org.fossify.calendar.extensions.calendarsDB
import org.fossify.calendar.helpers.Suscripcion""")
cambia(K + "activities/SuscripcionesActivity.kt",
       """import org.fossify.calendar.helpers.Suscripciones""",
       """import org.fossify.calendar.helpers.Suscripciones
import org.fossify.calendar.models.CalendarEntity""")
cambia(K + "activities/SuscripcionesActivity.kt",
       """        lista.visibility = if (suscripciones.isEmpty()) View.GONE else View.VISIBLE
        vacio.visibility = if (suscripciones.isEmpty()) View.VISIBLE else View.GONE
    }""",
       """        lista.visibility = if (suscripciones.isEmpty()) View.GONE else View.VISIBLE
        vacio.visibility = if (suscripciones.isEmpty()) View.VISIBLE else View.GONE
        // El nombre, el color y el icono buenos son los del calendario: si se cambian en
        // Gestionar calendarios, aqui tienen que verse igual. La base se lee fuera del hilo.
        ensureBackgroundThread {
            val mapa = try {
                calendarsDB.getCalendars().mapNotNull { c -> c.id?.let { it to c } }.toMap()
            } catch (ignorado: Exception) {
                emptyMap()
            }
            runOnUiThread {
                adaptador.calendarios = mapa
                adaptador.notifyDataSetChanged()
            }
        }
    }""")
cambia(K + "activities/SuscripcionesActivity.kt",
       """        var datos: List<Suscripcion> = emptyList()""",
       """        var datos: List<Suscripcion> = emptyList()
        var calendarios: Map<Long, CalendarEntity> = emptyMap()""")
cambia(K + "activities/SuscripcionesActivity.kt",
       """            val s = datos[position]
            holder.nombre.text = s.nombre
            holder.nombre.setTextColor(s.color)""",
       """            val s = datos[position]
            val calendario = calendarios[s.id]
            holder.nombre.text = calendario?.getDisplayTitleConIcono() ?: s.nombre
            holder.nombre.setTextColor(calendario?.color ?: s.color)""")

# 8) texto del campo
cambia("app/src/main/res/values/strings.xml",
       """</resources>""",
       """    <string name="icono_calendario">Icono (opcional, un emoji)</string>
</resources>""")

if fallos:
    print("FALLOS:", fallos)
    sys.exit(1)
print("todo aplicado")
