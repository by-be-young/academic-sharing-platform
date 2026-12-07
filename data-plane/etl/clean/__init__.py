"""清洗与字段归一模块（SPEC-ETL-001 R1-R11、§2.6）。"""

from .dictionaries import (
    DictionaryLoadError,
    FieldTaxonomyDict,
    InstitutionDict,
    default_field_taxonomy,
    default_institution_dict,
)
from .normalizer import (
    clean_batch,
    clean_record,
    clean_utf8_and_truncate,
    filter_privacy_dict,
    normalize_date,
    normalize_doi,
    normalize_institution,
    normalize_output_type,
    normalize_patent_no,
    normalize_person_name,
    normalize_title,
)

__all__ = [
    "DictionaryLoadError",
    "FieldTaxonomyDict",
    "InstitutionDict",
    "clean_batch",
    "clean_record",
    "clean_utf8_and_truncate",
    "default_field_taxonomy",
    "default_institution_dict",
    "filter_privacy_dict",
    "normalize_date",
    "normalize_doi",
    "normalize_institution",
    "normalize_output_type",
    "normalize_patent_no",
    "normalize_person_name",
    "normalize_title",
]
