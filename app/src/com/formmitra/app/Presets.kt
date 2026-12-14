package com.formmitra.app

enum class DocType(val label: String) {
    PHOTO("Photo"), SIGNATURE("Signature"), COMBINED("Photo + signature"),
    THUMB("Thumb impression"), DECLARATION("Declaration"), DOCUMENT("Document")
}

data class Preset(
    val id: String,
    val exam: String,
    val doc: DocType,
    val width: Int,
    val height: Int,
    val minKb: Int,
    val maxKb: Int,
    val dpi: Int,
    val note: String,
    val fileName: String? = null,
    val custom: Boolean = false
) {
    val specLine: String get() = "$width × $height px  |  $minKb–$maxKb KB  |  JPG"
    // Byte window that satisfies BOTH KB conventions (1 KB = 1000 and 1024 bytes)
    val minBytes: Int get() = minKb * 1024
    val maxBytes: Int get() = maxOf(minBytes + 512, maxKb * 1000)
}

object Presets {
    val all: List<Preset> = listOf(
        Preset("ssc-sig", "SSC (CGL / CHSL / GD / MTS)", DocType.SIGNATURE, 709, 236, 10, 20, 300,
            "Photo is captured live in the SSC form. Upload only this signature: black ink, sign large, not miniature."),
        Preset("ssc-photo", "SSC photo (only if upload is asked)", DocType.PHOTO, 350, 450, 20, 50, 200,
            "Most SSC forms capture a live photo. Use this only if your form asks for a photo upload."),
        Preset("wbpsc-photo", "WBPSC / WBCS / Miscellaneous / Clerkship", DocType.PHOTO, 138, 177, 20, 100, 100,
            "Official WBPSC guideline: within 3.5 × 4.5 cm, scan within 100 DPI, JPEG, maximum 100 KB; no official minimum was stated. 138 × 177 px is the guideline resizing example and 20 KB is an editable FormMitra floor. Source: pscwbapplication.in/pdf18/Guidelines-PSC.pdf."),
        Preset("wbpsc-sig", "WBPSC / WBCS / Miscellaneous / Clerkship", DocType.SIGNATURE, 138, 59, 10, 20, 100,
            "Blue/black ink on white paper, running handwriting, JPEG. Official guideline states a 100 KB limit, while some WBPSC mirrors state 20 KB; FormMitra uses the stricter editable 10–20 KB window. Confirm against your notice. Source: pscwbapplication.in/pdf18/Guidelines-PSC.pdf."),
        Preset("wbssc-combined", "WBSSC SLST / Non-Teaching", DocType.COMBINED, 350, 516, 30, 60, 200,
            "WBSSC asks for ONE combined JPG: passport-size photo with your signature below it, 30–60 KB. Official FAQ states no pixel dimensions, so 350 × 516 px is only an editable starting canvas. Prepare/crop the whole combined image, not separate files. Source: westbengalssc.com/otr/recruitment/."),
        Preset("wbbpe-photo", "WBBPE Primary TET / Primary Teacher", DocType.PHOTO, 350, 450, 5, 100, 200,
            "Recent passport-size colour photo, 5–100 KB. No official pixel dimensions were found, so 350 × 450 px is an editable starting canvas. Source note: WBBPE Primary TET 2023 / Primary Teacher Recruitment 2025 checklist via wbbpe.wb.gov.in notice index."),
        Preset("wbbpe-sig", "WBBPE Primary TET / Primary Teacher", DocType.SIGNATURE, 350, 100, 5, 100, 200,
            "Scanned signature, 5–100 KB. No official pixel dimensions were found, so 350 × 100 px is an editable starting canvas. Source note: WBBPE Primary TET 2023 / Primary Teacher Recruitment 2025 checklist via wbbpe.wb.gov.in notice index."),
        Preset("wbpolice-photo", "WB Police Constable / SI (WBPRB)", DocType.PHOTO, 138, 177, 10, 50, 100,
            "Recent colour photo within 3 months, white background, 3.5 × 4.5 cm, JPG. Source: WBPRB SI/Constable 2024 Information to Applicants, prb.wb.gov.in."),
        Preset("wbpolice-sig", "WB Police Constable / SI (WBPRB)", DocType.SIGNATURE, 350, 63, 5, 20, 100,
            "Full signature in long hand, 9.2 × 1.7 cm, JPG. Source: WBPRB SI/Constable 2024 Information to Applicants, prb.wb.gov.in."),
        Preset("kolkata-police-photo", "Kolkata Police Constable / SI / Sergeant", DocType.PHOTO, 138, 177, 10, 50, 100,
            "Recent colour photo within 3 months, white background, 3.5 × 4.5 cm, JPG. Source: WBPRB Kolkata Police Constable 2024 / SI-Sergeant 2023 notices, prb.wb.gov.in."),
        Preset("kolkata-police-sig", "Kolkata Police Constable / SI / Sergeant", DocType.SIGNATURE, 350, 63, 5, 20, 100,
            "Full name and surname in long hand, 9.2 × 1.7 cm, JPG. Source: WBPRB Kolkata Police Constable 2024 / SI-Sergeant 2023 notices, prb.wb.gov.in."),
        Preset("wbhrb-photo", "WB Health Recruitment Board (WBHRB)", DocType.PHOTO, 350, 450, 5, 2000, 200,
            "Recent colour front-facing passport-size photo, single-colour background, face covering about 60%. WBHRB advertisements state no separate photo dimensions/KB range; documents clause mentions maximum 2 MB. 350 × 450 px and the 5 KB floor are editable starting values—check the live portal. Source: WBHRB advertisements, hrb.wb.gov.in."),
        Preset("wbhrb-sig", "WB Health Recruitment Board (WBHRB)", DocType.SIGNATURE, 350, 100, 5, 2000, 200,
            "Full running signature in blue/black ballpoint on white paper; no initials. WBHRB advertisements state no separate signature dimensions/KB range; documents clause mentions maximum 2 MB. 350 × 100 px and the 5 KB floor are editable starting values—check the live portal. Source: WBHRB advertisements, hrb.wb.gov.in."),
        Preset("wbsedcl-photo", "WBSEDCL", DocType.PHOTO, 413, 531, 80, 200, 300,
            "3.5 × 4.5 cm JPG/JPEG, 80–200 KB. Pixel size is the editable 300 DPI conversion. Source: WBSEDCL Notification MPP/2025/04, wbsedcl.in careers."),
        Preset("wbsedcl-sig", "WBSEDCL", DocType.SIGNATURE, 709, 236, 80, 200, 300,
            "Signature on white paper in blue/black ink, not capital letters, JPG/JPEG, 80–200 KB. Notification states no signature dimensions; 709 × 236 px is an editable starting canvas. Source: WBSEDCL Notification MPP/2025/04, wbsedcl.in careers."),
        Preset("icds-photo", "ICDS Anganwadi (Paschim Bardhaman)", DocType.PHOTO, 180, 230, 25, 50, 200,
            "District/project-specific preset, not a verified statewide ICDS rule: colour passport photo within 6 months, white/whitish background. Source: Paschim Bardhaman ICDS project notices dated 21 Aug 2024."),
        Preset("icds-sig", "ICDS Anganwadi (Paschim Bardhaman)", DocType.SIGNATURE, 160, 70, 10, 20, 200,
            "District/project-specific preset, not a verified statewide ICDS rule: full signature in black/blue ink. Source: Paschim Bardhaman ICDS project notices dated 21 Aug 2024."),
        Preset("ibps-photo", "IBPS / SBI Bank", DocType.PHOTO, 200, 230, 20, 50, 200,
            "Recent passport-style colour photo, light (preferably white) background, no cap or dark glasses."),
        Preset("ibps-sig", "IBPS / SBI Bank", DocType.SIGNATURE, 140, 60, 10, 20, 200,
            "Black ink on white paper. NOT in capital letters."),
        Preset("ibps-thumb", "IBPS / SBI Bank", DocType.THUMB, 240, 240, 20, 50, 200,
            "Left thumb impression, black or blue ink on white paper, not smudged."),
        Preset("ibps-decl", "IBPS / SBI Bank", DocType.DECLARATION, 800, 400, 50, 100, 200,
            "Handwritten declaration in English, black ink, your own handwriting, not capitals."),
        Preset("upsc-photo", "UPSC (CSE / NDA / CDS)", DocType.PHOTO, 600, 600, 20, 200, 200,
            "Plain white background, face covers at least 75% of the photo, both ears visible. File must be named photo.jpg.",
            fileName = "photo.jpg"),
        Preset("upsc-sig", "UPSC (CSE / NDA / CDS)", DocType.SIGNATURE, 400, 400, 20, 100, 200,
            "Sign THREE times, one below the other, black ink on plain white paper — one image. File must be named signature.jpg.",
            fileName = "signature.jpg"),
        Preset("rrb-sig", "RRB Railway (NTPC / Group D)", DocType.SIGNATURE, 280, 160, 30, 49, 200,
            "Photo is captured live in the RRB form. Signature: black ink, running hand, centred in the box."),
        Preset("nta-photo", "NTA NEET / JEE Main", DocType.PHOTO, 350, 450, 10, 200, 200,
            "White background, face covers 80% of the image, ears visible, no mask."),
        Preset("nta-sig", "NTA NEET / JEE Main", DocType.SIGNATURE, 300, 100, 10, 100, 200,
            "Clearly legible signature, black ink on white paper."),
        Preset("neet-fingers", "NEET fingers + thumbs", DocType.THUMB, 800, 600, 50, 200, 200,
            "All fingers and both thumbs of both hands on one white sheet."),
        Preset("passport", "Indian Passport", DocType.PHOTO, 630, 810, 10, 250, 300,
            "35 × 45 mm, plain white background, face 80–85% of frame. In India the photo is usually captured at the PSK."),
        Preset("pan-photo", "PAN Card (Protean / NSDL)", DocType.PHOTO, 197, 276, 1, 20, 200,
            "2.5 × 3.5 cm at 200 DPI, colour, white background. Strictest published limit used."),
        Preset("pan-sig", "PAN Card (Protean / NSDL)", DocType.SIGNATURE, 354, 157, 1, 10, 200,
            "4.5 × 2 cm at 200 DPI, dark ink on white paper. Strictest published limit used."),
        Preset("custom", "Custom size", DocType.DOCUMENT, 350, 450, 10, 50, 200,
            "Set your own pixels and KB range — for any other form.", custom = true)
    )
}
