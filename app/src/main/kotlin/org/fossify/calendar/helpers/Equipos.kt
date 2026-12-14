package org.fossify.calendar.helpers

/**
 * La tabla de equipos de la app: clave del club, nombre, estadio con su ciudad, la foto que
 * le toca (clave de escena) y el pais. Una fila por linea, campos separados por |.
 *
 * La armo a mano con fuente por club (ver datos/equipos.csv). Los estadios son los de local;
 * cuando un club cambia de sede o comparte estadio, la nota va en el CSV.
 * Si una clave de escena todavia no tiene archivo, la app cae en la ilustracion neutra: no rompe.
 */
object EquiposDelApk {
    const val TABLA = """6_e_futbol_club|6 E Fútbol Club||estadio_neutro|Venezuela
ac_milan|AC Milan|San Siro (Giuseppe Meazza), Milán|estadio_san_siro|Italia
aek_athens|AEK Athens|OPAP Arena (Agia Sofía), Nea Filadelfia (Atenas)|estadio_agia_sofia|Grecia
alaves|Alaves|Mendizorroza, Vitoria|estadio_neutro|España
aldosivi|Aldosivi|José María Minella, Mar del Plata|estadio_jose_maria_minella|Argentina
alianza_valledupar|Alianza Valledupar|Armando Maestre Pavajeau, Valledupar|estadio_neutro|Colombia
america_de_cali|America de Cali|Pascual Guerrero, Cali|estadio_pascual_guerrero|Colombia
argentina|Argentina|Estadio Monumental, Buenos Aires|estadio_monumental|Argentina
arsenal|Arsenal|Emirates Stadium, Londres|estadio_emirates|Inglaterra
as_monaco|AS Mónaco|Stade Louis II, Mónaco|estadio_louis_ii|Mónaco
as_roma|AS Roma|Stadio Olimpico, Roma|estadio_olimpico|Italia
aston_villa|Aston Villa|Villa Park, Birmingham|estadio_villa_park|Inglaterra
athletic|Athletic|San Mamés, Bilbao|estadio_sanmames|España
athletic_club|Athletic Club|San Mamés, Bilbao|estadio_sanmames|España
atletico_bucaramanga|Atletico Bucaramanga|Américo Montanini, Bucaramanga|estadio_americo_montanini|Colombia
atletico_de_madrid|Atletico de Madrid|Metropolitano, Madrid|estadio_metropolitano_madrid|España
atletico_mineiro|Atletico Mineiro|Arena MRV, Belo Horizonte|estadio_neutro|Brasil
atletico_nacional|Atletico Nacional|Atanasio Girardot, Medellín|estadio_atanasio|Colombia
barcelona|Barcelona|Camp Nou, Barcelona|estadio_campnou|España
bayer_leverkusen|Bayer Leverkusen|BayArena, Leverkusen|estadio_bayarena|Alemania
bayern_munchen|Bayern München|Allianz Arena, Múnich|estadio_allianz_arena|Alemania
belgrano|Belgrano|Gigante de Alberdi, Córdoba|estadio_neutro|Argentina
boca_juniors|Boca Juniors|La Bombonera, Buenos Aires|estadio_bombonera|Argentina
boca_juniors_de_cali|Boca Juniors de Cali|Pascual Guerrero, Cali|estadio_pascual_guerrero|Colombia
borussia_dortmund|Borussia Dortmund|Signal Iduna Park, Dortmund|estadio_signaliduna|Alemania
brentford|Brentford|Gtech Community Stadium, Londres|estadio_gtech|Inglaterra
celta_de_vigo|Celta de Vigo|Balaídos, Vigo|estadio_neutro|España
chelsea|Chelsea|Stamford Bridge, Londres|estadio_stamford_bridge|Inglaterra
chile|Chile|Estadio Nacional Julio Martínez Prádanos, Santiago|estadio_nacional_chile|Chile
colombia|Colombia|Estadio Metropolitano Roberto Meléndez, Barranquilla|estadio_metropolitano_roberto_melendez|Colombia
colombia_sub_17|Colombia Sub-17||estadio_neutro|Colombia
crystal_palace|Crystal Palace|Selhurst Park, Londres|estadio_selhurst_park|Inglaterra
cska_sofia|CSKA Sofía|Estadio Balgarska Armia, Sofía|estadio_balgarska_armia|Bulgaria
cucuta_deportivo|Cucuta Deportivo|General Santander, Cúcuta|estadio_general_santander|Colombia
dep_concordia|Dep Concordia||estadio_neutro|Venezuela
deportes_quindio|Deportes Quindio|Centenario de Armenia, Armenia|estadio_centenario_armenia|Colombia
deportes_tolima|Deportes Tolima|Manuel Murillo Toro, Ibagué|estadio_manuel_murillo_toro|Colombia
deportivo_alaves|Deportivo Alaves|Mendizorroza, Vitoria|estadio_neutro|España
deportivo_cali|Deportivo Cali|Estadio Deportivo Cali, Palmira|estadio_deportivo_cali|Colombia
deportivo_de_la_coruna|Deportivo de la Coruna|Riazor, A Coruña|estadio_neutro|España
deportivo_independiente_medellin|Deportivo Independiente Medellin|Atanasio Girardot, Medellín|estadio_atanasio|Colombia
deportivo_pasto|Deportivo Pasto|Departamental Libertad, Pasto|estadio_departamental_libertad|Colombia
deportivo_pereira|Deportivo Pereira|Hernán Ramírez Villegas, Pereira|estadio_hernan_ramirez_villegas|Colombia
egipto_sub_17|Egipto Sub-17||estadio_neutro|Egipto
eintracht_frankfurt|Eintracht Frankfurt|Deutsche Bank Park, Fráncfort|estadio_deutsche_bank_park|Alemania
elche_cf|Elche CF|Martínez Valero, Elche|estadio_neutro|España
envigado|Envigado|Polideportivo Sur, Envigado|estadio_polideportivo_sur|Colombia
envigado_fc|Envigado FC|Polideportivo Sur, Envigado|estadio_polideportivo_sur|Colombia
espanyol|Espanyol|RCDE Stadium, Cornellà de Llobregat|estadio_neutro|España
estudiantes|Estudiantes|Jorge Luis Hirschi, La Plata|estadio_hirschi|Argentina
estudiantes_de_la_plata|Estudiantes de la Plata|Jorge Luis Hirschi, La Plata|estadio_neutro|Argentina
everton|Everton|Hill Dickinson Stadium, Liverpool|estadio_hill_dickinson|Inglaterra
fc_barcelona|FC Barcelona|Camp Nou, Barcelona|estadio_campnou|España
fcb|Fcb|Camp Nou, Barcelona|estadio_campnou|España
flamengo|Flamengo|Maracaná, Río de Janeiro|estadio_maracana|Brasil
fluminense|Fluminense|Maracaná, Río de Janeiro|estadio_maracana|Brasil
fortaleza|Fortaleza CEIF|Metropolitano de Techo, Bogotá|estadio_techo|Colombia
fortaleza_ceif|Fortaleza Ceif|Metropolitano de Techo, Bogotá|estadio_techo|Colombia
fortaleza_fc|Fortaleza FC|Metropolitano de Techo, Bogotá|estadio_techo|Colombia
fortaleza_futbol_club|Fortaleza Fútbol Club|Metropolitano de Techo, Bogotá|estadio_techo|Colombia
fulham|Fulham|Craven Cottage, Londres|estadio_craven_cottage|Inglaterra
genoa|Genoa|Stadio Luigi Ferraris, Génova|estadio_luigi_ferraris|Italia
getafe_cf|Getafe CF|Coliseum, Getafe|estadio_neutro|España
gimnasia_y_esgrima_lp|Gimnasia y Esgrima LP|Juan Carmelo Zerillo, La Plata|estadio_neutro|Argentina
gimnasia_y_esgrima_mendoza|Gimnasia y Esgrima Mendoza|Víctor Antonio Legrotaglie, Mendoza|estadio_legrotaglie|Argentina
girona_fc|Girona FC|Montilivi, Girona|estadio_neutro|España
independiente|Independiente|Libertadores de América, Avellaneda|estadio_neutro|Argentina
independiente_medellin|Independiente Medellin|Atanasio Girardot, Medellín|estadio_atanasio|Colombia
independiente_santa_fe|Independiente Santa Fe|El Campín, Bogotá|estadio_elcampin|Colombia
inter|Inter|San Siro (Giuseppe Meazza), Milán|estadio_san_siro|Italia
internacional_br|Internacional BR|Beira-Rio, Porto Alegre|estadio_neutro|Brasil
internacional_de_bogota|Internacional de Bogota|Metropolitano de Techo, Bogotá|estadio_neutro|Colombia
ivc|Independiente Valle del Cauca|Estadio Francisco Rivera Escobar, Palmira|estadio_francisco_rivera_escobar|Colombia
jaguares_fc|Jaguares FC|Estadio Jaraguay, Montería|estadio_jaraguay|Colombia
japon_sub_17|Japón Sub-17||estadio_neutro|Japón
junior|Junior|Metropolitano Roberto Meléndez, Barranquilla|estadio_metropolitano_roberto_melendez|Colombia
juventus|Juventus|Allianz Stadium (Juventus Stadium), Turín|estadio_juventus|Italia
lanus|Lanus|Ciudad de Lanús, Lanús|estadio_ciudad_de_lanus|Argentina
las_6_e_fc|Las 6 E FC||estadio_neutro|Venezuela
las_casitas_fc|Las Casitas FC||estadio_neutro|Venezuela
lask|LASK|Raiffeisen Arena, Linz|estadio_raiffeisen|Austria
legendarios_fs|Legendarios FS||estadio_neutro|Venezuela
levante_ud|Levante UD|Ciudad de Valencia, Valencia|estadio_neutro|España
liverpool|Liverpool|Anfield, Liverpool|estadio_anfield|Inglaterra
liverpool_fc|Liverpool FC|Anfield, Liverpool|estadio_anfield|Inglaterra
llaneros_fc|Llaneros FC|Bello Horizonte, Villavicencio|estadio_bello_horizonte|Colombia
los_medanos_fc|Los Médanos FC||estadio_neutro|Venezuela
lyon|Lyon|Groupama Stadium, Décines-Charpieu (Lyon)|estadio_groupama|Francia
malaga_cf|Malaga CF|La Rosaleda, Málaga|estadio_neutro|España
mallorca|Mallorca|Son Moix, Palma de Mallorca|estadio_neutro|España
manchester_city|Manchester City|Etihad Stadium, Mánchester|estadio_etihad|Inglaterra
manchester_united|Manchester United|Old Trafford, Mánchester|estadio_old_trafford|Inglaterra
medellin|Medellin|Atanasio Girardot, Medellín|estadio_atanasio|Colombia
millonarios|Millonarios|El Campín, Bogotá|estadio_elcampin|Colombia
monaco|Mónaco|Stade Louis II, Mónaco|estadio_louis_ii|Mónaco
montevideo_city_torque|Montevideo City Torque|Estadio Charrúa, Montevideo|estadio_charrua|Uruguay
napoli|Napoli|Stadio Diego Armando Maradona, Nápoles|estadio_maradona|Italia
newcastle_united|Newcastle United|St James' Park, Newcastle|estadio_stjames|Inglaterra
newell_s_old_boys|Newell S Old Boys|Marcelo Bielsa, Rosario|estadio_neutro|Argentina
nueva_cabimas_fc|Nueva Cabimas FC||estadio_neutro|Venezuela
olympique_de_marseille|Olympique de Marseille|Stade Vélodrome, Marsella|estadio_velodrome|Francia
olympique_lyonnais|Olympique Lyonnais|Groupama Stadium, Décines-Charpieu (Lyon)|estadio_groupama|Francia
once_caldas|Once Caldas|Palogrande, Manizales|estadio_palogrande|Colombia
osasuna|Osasuna|El Sadar, Pamplona|estadio_neutro|España
palmeiras|Palmeiras|Allianz Parque, São Paulo|estadio_neutro|Brasil
paris_saint_germain|Paris Saint-Germain|Parc des Princes, París|estadio_parc_des_princes|Francia
psg|PSG|Parc des Princes, París|estadio_parc_des_princes|Francia
psv_eindhoven|PSV Eindhoven|Philips Stadion, Eindhoven|estadio_philips|Países Bajos
racing_club|Racing Club|Presidente Perón, Avellaneda|estadio_neutro|Argentina
racing_de_santander|Racing de Santander|El Sardinero, Santander|estadio_el_sardinero|España
rayo_vallecano|Rayo Vallecano|Estadio de Vallecas, Madrid|estadio_neutro|España
rb_leipzig|RB Leipzig|Red Bull Arena, Leipzig|estadio_red_bull_arena|Alemania
real_betis|Real Betis|Estadio La Cartuja, Sevilla|estadio_neutro|España
real_cartagena|Real Cartagena|Jaime Morón León, Cartagena de Indias|estadio_jaime_moron|Colombia
real_cundinamarca|Real Cundinamarca|Municipal de Mosquera, Mosquera|estadio_neutro|Colombia
real_madrid|Real Madrid|Santiago Bernabéu, Madrid|estadio_bernabeu|España
real_oviedo|Real Oviedo|Carlos Tartiere, Oviedo|estadio_neutro|España
real_sociedad|Real Sociedad|Reale Arena (Anoeta), San Sebastián|estadio_reale_arena|España
river_plate|River Plate|Estadio Monumental, Buenos Aires|estadio_monumental|Argentina
rm|Rm|Santiago Bernabéu, Madrid|estadio_bernabeu|España
roma|Roma|Stadio Olimpico, Roma|estadio_olimpico|Italia
rosario_central|Rosario Central|Gigante de Arroyito, Rosario|estadio_gigante|Argentina
santa_fe|Santa Fe|El Campín, Bogotá|estadio_elcampin|Colombia
schalke_04|Schalke 04|Veltins-Arena, Gelsenkirchen|estadio_veltins|Alemania
sevilla|Sevilla|Ramón Sánchez-Pizjuán, Sevilla|estadio_neutro|España
sevilla_fc|Sevilla FC|Ramón Sánchez-Pizjuán, Sevilla|estadio_sanchez_pizjuan|España
shakhtar_donetsk|Shakhtar Donetsk|Arena Lviv, Lviv|estadio_arena_lviv|Ucrania
slavia_praha|Slavia Praha|Fortuna Arena (Eden), Praga|estadio_fortuna_arena|República Checa
sunderland|Sunderland|Stadium of Light, Sunderland|estadio_stadium_of_light|Inglaterra
tigres|Tigres|Metropolitano de Techo, Bogotá|estadio_neutro|Colombia
tigres_fc|Tigres FC|Metropolitano de Techo, Bogotá|estadio_neutro|Colombia
tottenham_hotspur|Tottenham Hotspur|Tottenham Hotspur Stadium, Londres|estadio_tottenham|Inglaterra
ue_tavernes|UE Tavernes|Municipal de Tavernes, Tavernes de la Valldigna (Valencia)|estadio_municipal_tavernes|España
union_magdalena|Union Magdalena|Sierra Nevada, Santa Marta|estadio_sierra_nevada|Colombia
uruguay|Uruguay|Estadio Centenario, Montevideo|estadio_centenario|Uruguay
valencia_cf|Valencia CF|Mestalla, Valencia|estadio_mestalla|España
vasco_da_gama|Vasco Da Gama|São Januário, Río de Janeiro|estadio_sao_januario|Brasil
velez_sarsfield|Velez Sarsfield|José Amalfitani, Buenos Aires|estadio_neutro|Argentina
viking|Viking FK|SR-Bank Arena (Viking Stadion), Stavanger|estadio_viking|Noruega
villarreal|Villarreal|La Cerámica, Villarreal|estadio_neutro|España
villarreal_cf|Villarreal CF|La Cerámica, Villarreal|estadio_neutro|España"""
}

/** Un equipo de la tabla: lo que la app ya sabe sin preguntar nada. */
data class Equipo(val clave: String, val nombre: String, val estadio: String, val escena: String, val pais: String)

object Equipos {
    val todos: List<Equipo> by lazy {
        EquiposDelApk.TABLA.lineSequence()
            .mapNotNull { linea ->
                val p = linea.split('|')
                if (p.size < 4) null
                else Equipo(p[0].trim(), p[1].trim(), p[2].trim(), p[3].trim(), p.getOrElse(4) { "" }.trim())
            }
            .toList()
    }

    fun porClave(clave: String): Equipo? {
        val buscada = clave.trim().lowercase()
        if (buscada.isEmpty()) return null
        return todos.firstOrNull { it.clave == buscada }
    }

    fun porNombre(nombre: String): Equipo? {
        val buscado = nombre.trim().lowercase()
        return todos.firstOrNull { it.nombre.lowercase() == buscado }
    }
}
