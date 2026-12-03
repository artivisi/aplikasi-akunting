package com.artivisi.accountingfinance.enums;

import java.util.Arrays;
import java.util.List;

/** Figures reported per SPT line in the filing register (issue #67), with the filing type each belongs to. */
public enum TaxFilingLineKey {
    DPP_FP01(TaxFilingType.PPN, "dppFp01", "DPP penyerahan kode 01"),
    DPP_FP02(TaxFilingType.PPN, "dppFp02", "DPP penyerahan kode 02 (pemungut instansi pemerintah)"),
    DPP_FP03(TaxFilingType.PPN, "dppFp03", "DPP penyerahan kode 03 (pemungut lain)"),
    DPP_FP04(TaxFilingType.PPN, "dppFp04", "DPP penyerahan kode 04 (DPP nilai lain)"),
    DPP_FP07(TaxFilingType.PPN, "dppFp07", "DPP penyerahan kode 07 (tidak dipungut)"),
    DPP_FP08(TaxFilingType.PPN, "dppFp08", "DPP penyerahan kode 08 (dibebaskan)"),
    DPP_EKSPOR_JASA(TaxFilingType.PPN, "dppEksporJasa", "DPP ekspor jasa"),
    DPP_TIDAK_DIPUNGUT(TaxFilingType.PPN, "dppTidakDipungut", "Penyerahan tanpa PPN lainnya"),
    PPN_KELUARAN(TaxFilingType.PPN, "ppnKeluaran", "PPN keluaran"),
    PPN_DIPUNGUT_PEMUNGUT(TaxFilingType.PPN, "ppnDipungutPemungut", "PPN dipungut pemungut"),
    PPN_MASUKAN_DIKREDITKAN(TaxFilingType.PPN, "ppnMasukanDikreditkan", "PPN masukan dikreditkan"),
    PPN_KOMPENSASI_MASA_SEBELUMNYA(TaxFilingType.PPN, "ppnKompensasiMasaSebelumnya", "Kompensasi lebih bayar masa sebelumnya"),
    LEBIH_BAYAR_DIKOMPENSASIKAN(TaxFilingType.PPN, "lebihBayarDikompensasikan", "Lebih bayar dikompensasikan ke masa berikutnya"),
    BRUTO_PEGAWAI(TaxFilingType.PPH21, "brutoPegawai", "Bruto pegawai"),
    PPH21_PEGAWAI(TaxFilingType.PPH21, "pph21Pegawai", "PPh 21 pegawai"),
    BRUTO_BUKAN_PEGAWAI(TaxFilingType.PPH21, "brutoBukanPegawai", "Bruto bukan pegawai"),
    PPH21_BUKAN_PEGAWAI(TaxFilingType.PPH21, "pph21BukanPegawai", "PPh 21 bukan pegawai"),
    PPH26(TaxFilingType.PPH21, "pph26", "PPh 26"),
    DPP_PPH23(TaxFilingType.PPH23_UNIFIKASI, "dppPph23", "DPP PPh 23"),
    PPH23(TaxFilingType.PPH23_UNIFIKASI, "pph23", "PPh 23"),
    DPP_PPH4A2(TaxFilingType.PPH23_UNIFIKASI, "dppPph4a2", "DPP PPh 4 ayat (2)"),
    PPH4A2(TaxFilingType.PPH23_UNIFIKASI, "pph4a2", "PPh 4 ayat (2)"),
    ANGSURAN(TaxFilingType.PPH25, "angsuran", "Angsuran PPh 25 masa ini");

    private final TaxFilingType filingType;
    private final String key;
    private final String label;

    TaxFilingLineKey(TaxFilingType filingType, String key, String label) {
        this.filingType = filingType;
        this.key = key;
        this.label = label;
    }

    public TaxFilingType getFilingType() {
        return filingType;
    }

    public String getKey() {
        return key;
    }

    public String getLabel() {
        return label;
    }

    public static List<TaxFilingLineKey> of(TaxFilingType type) {
        return Arrays.stream(values()).filter(k -> k.filingType == type).toList();
    }

    public static TaxFilingLineKey of(TaxFilingType type, String key) {
        return Arrays.stream(values()).filter(k -> k.filingType == type && k.key.equals(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Baris \"" + key + "\" tidak dikenal untuk " + type.name()
                        + "; yang berlaku: " + of(type).stream().map(TaxFilingLineKey::getKey).toList()));
    }
}
